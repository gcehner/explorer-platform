package com.gregisoft.explorer.tour.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.gregisoft.explorer.tour.api.ManagementPhotoResponse;
import com.gregisoft.explorer.tour.api.ManagementPhotoResponse.Gallery;
import com.gregisoft.explorer.tour.entity.Photo;
import com.gregisoft.explorer.tour.entity.Tour;
import com.gregisoft.explorer.tour.photo.ImageProcessor.Variant;
import com.gregisoft.explorer.tour.photo.PhotoProcessingException;
import com.gregisoft.explorer.tour.photo.PhotoStorage;
import com.gregisoft.explorer.tour.repository.TourRepository;
import com.gregisoft.explorer.tour.type.PublicationStatus;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@ApplicationScoped
public class PhotoService {
    private static final System.Logger LOG = System.getLogger(PhotoService.class.getName());
    private final TourRepository tours;
    private final EntityManager em;
    private final PhotoStorage storage;
    private final TransactionSynchronizationRegistry transactions;
    private final long maxBytes;

    public PhotoService(TourRepository tours, EntityManager em, PhotoStorage storage,
                        TransactionSynchronizationRegistry transactions,
                        @ConfigProperty(name = "explorer.photos.max-original-bytes", defaultValue = "31457280") long maxBytes) {
        this.tours = tours;
        this.em = em;
        this.storage = storage;
        this.transactions = transactions;
        this.maxBytes = maxBytes;
    }

    @Transactional
    public Gallery list(long tourId) {
        return Gallery.from(tour(tourId));
    }

    @Transactional(Transactional.TxType.NOT_SUPPORTED)
    public ManagementPhotoResponse upload(long tourId, Path file, String filename, long size) {
        String safeName = filename == null ? "" : filename.substring(
                Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\')) + 1).strip();
        if (safeName.isEmpty() || safeName.codePoints().anyMatch(Character::isISOControl)
                || safeName.codePointCount(0, safeName.length()) > 255) {
            throw TourUpdateException.badRequest("A valid image filename is required (maximum 255 characters).");
        }
        if (size <= 0) throw TourUpdateException.badRequest("The photograph is empty.");
        if (size > maxBytes) throw TourUpdateException.photoError(413, "The photograph exceeds the upload size limit.");
        QuarkusTransaction.requiringNew().run(() -> tour(tourId));

        PhotoStorage.StoredPhoto staged = null;
        try (var upload = Files.newInputStream(file)) {
            staged = storage.storeWithMetadata(tourId, upload);
        } catch (PhotoProcessingException e) {
            throw uploadError(e);
        } catch (IOException e) {
            if (staged != null) cleanup(staged.key());
            LOG.log(System.Logger.Level.WARNING, "Could not read the temporary photo upload.");
            throw TourUpdateException.photoError(500, "Could not read the uploaded photograph.");
        }

        PhotoStorage.StoredPhoto stored = staged;
        var outcome = new AtomicInteger(Status.STATUS_UNKNOWN);
        try {
            return QuarkusTransaction.requiringNew().call(() -> {
                transactions.registerInterposedSynchronization(new Synchronization() {
                    @Override public void beforeCompletion() {}
                    @Override public void afterCompletion(int status) { outcome.set(status); }
                });
                Tour tour = lockedTour(tourId);
                var existing = tour.getPhotos();
                var photo = new Photo(stored.key(), nextOrder(tour, existing), safeName, stored.image().format().mimeType(),
                        stored.sizeBytes(), stored.image().width(), stored.image().height(), stored.sha256(),
                        OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS));
                tour.addPhoto(photo);
                em.persist(photo);
                if (existing.isEmpty()) tour.selectCoverPhoto(photo);
                em.flush();
                return ManagementPhotoResponse.from(tourId, photo);
            });
        } catch (RuntimeException e) {
            if (outcome.get() == Status.STATUS_ROLLEDBACK && !isReferencedAfterRollback(tourId, stored.key())) {
                cleanup(stored.key());
            }
            else {
                LOG.log(System.Logger.Level.WARNING, "Photo upload transaction requires reconciliation for bundle "
                        + stored.key() + ", completion status " + outcome.get());
            }
            if (e instanceof TourUpdateException expected) throw expected;
            throw TourUpdateException.photoError(500, "Could not save the photograph.");
        }
    }

    @Transactional
    public ManagementPhotoResponse patch(long tourId, long photoId, ObjectNode patch) {
        fields(patch, Set.of("caption", "focalPointX", "focalPointY"));
        Photo photo = owned(lockedTour(tourId), photoId);
        String caption = photo.getCaption();
        if (patch.has("caption")) {
            JsonNode supplied = patch.get("caption");
            if (!supplied.isNull() && !supplied.isTextual()) {
                throw TourUpdateException.unprocessable("Caption must be a string or null.");
            }
            caption = supplied.isNull() ? null : supplied.textValue();
            if (caption != null && caption.indexOf(0) >= 0) {
                throw TourUpdateException.unprocessable("Caption must not contain NUL.");
            }
        }
        try {
            photo.updateEditorialMetadata(caption, coordinate(patch, "focalPointX", photo.getFocalPointX()),
                    coordinate(patch, "focalPointY", photo.getFocalPointY()));
        } catch (IllegalArgumentException e) {
            throw TourUpdateException.unprocessable(e.getMessage());
        }
        return ManagementPhotoResponse.from(tourId, photo);
    }

    @Transactional
    public Gallery reorder(long tourId, ObjectNode request) {
        fields(request, Set.of("photoIds"));
        JsonNode ids = request.path("photoIds");
        if (!ids.isArray()) throw TourUpdateException.badRequest("photoIds must be an array.");
        Tour tour = lockedTour(tourId);
        var existing = tour.getPhotos().stream().collect(Collectors.toMap(Photo::getId, photo -> photo));
        var order = new ArrayList<Photo>();
        Set<Long> seen = new HashSet<>();
        for (JsonNode value : ids) {
            long id = photoId(value);
            if (!seen.add(id) || !existing.containsKey(id)) throw invalidOrder();
            order.add(existing.get(id));
        }
        if (order.size() != existing.size()) throw invalidOrder();
        tour.setPhotoOrder(order);
        return Gallery.from(tour);
    }

    @Transactional
    public Gallery cover(long tourId, ObjectNode request) {
        fields(request, Set.of("photoId"));
        Tour tour = lockedTour(tourId);
        JsonNode value = request.get("photoId");
        if (value == null) throw TourUpdateException.badRequest("photoId is required. Use null to clear the cover.");
        if (value.isNull()) tour.clearCoverPhoto();
        else tour.selectCoverPhoto(owned(tour, photoId(value)));
        return Gallery.from(tour);
    }

    @Transactional(Transactional.TxType.NOT_SUPPORTED)
    public void delete(long tourId, long photoId) {
        String key;
        try {
            key = QuarkusTransaction.requiringNew().call(() -> {
                Tour tour = lockedTour(tourId);
                Photo photo = owned(tour, photoId);
                tour.removePhoto(photo);
                tour.setPhotoOrder(ordered(tour));
                return photo.hasManagedMedia() ? photo.getImageReference() : null;
            });
        } catch (TourUpdateException expected) {
            throw expected;
        } catch (RuntimeException error) {
            LOG.log(System.Logger.Level.WARNING, "Photo deletion transaction did not confirm commit for photo "
                    + photoId + " on tour " + tourId + ". Retaining media for reconciliation.");
            throw TourUpdateException.photoError(500, "Could not remove the photograph.");
        }
        if (key != null && !cleanup(key)) {
            throw TourUpdateException.photoError(500,
                    "The photo record was removed, but media cleanup failed. Reconciliation is required.");
        }
    }

    @Transactional
    public MediaInfo mediaInfo(long tourId, long photoId, boolean management, Variant variant) {
        var query = em.createQuery("""
                select p from Photo p join p.tour t
                where p.id = :photoId and t.id = :tourId
                    and (:management = true or t.publicationStatus = :published)
                """, Photo.class);
        Photo photo = query.setParameter("photoId", photoId).setParameter("tourId", tourId)
                .setParameter("management", management).setParameter("published", PublicationStatus.PUBLISHED)
                .getSingleResultOrNull();
        if (photo == null || !photo.hasManagedMedia() || (!management && variant == null)) throw missingPhoto();
        return new MediaInfo(photo.getImageReference(), variant == null ? photo.getOriginalMimeType() : "image/webp",
                variant == null ? photo.getOriginalFilename() : null);
    }

    // The local JDBC resource can report a failed commit as rollback even after transport loss.
    // Wait for the same database lock, then check whether the staged key actually committed.
    private boolean isReferencedAfterRollback(long tourId, String key) {
        try {
            return QuarkusTransaction.requiringNew().timeout(10).call(() -> {
                tours.findByIdForUpdate(tourId);
                return em.createQuery("select count(p) from Photo p where p.imageReference = :key and p.originalSha256 is not null",
                                Long.class).setParameter("key", key).getSingleResult() != 0;
            });
        } catch (RuntimeException e) {
            return true; // Keep the bundle whenever the durable outcome cannot be established.
        }
    }

    private boolean cleanup(String key) {
        try {
            storage.delete(key);
            return true;
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Photo bundle cleanup failed. Reconcile bundle " + key);
            return false;
        }
    }

    private Tour tour(long id) {
        return tours.findById(id).orElseThrow(() -> TourUpdateException.photoError(404, "Tour was not found."));
    }

    private Tour lockedTour(long id) {
        return tours.findByIdForUpdate(id).orElseThrow(() -> TourUpdateException.photoError(404, "Tour was not found."));
    }

    private static Photo owned(Tour tour, long photoId) {
        return tour.getPhotos().stream().filter(photo -> photo.getId() == photoId).findFirst()
                .orElseThrow(PhotoService::missingPhoto);
    }

    private static List<Photo> ordered(Tour tour) {
        return tour.getPhotos().stream().sorted(Comparator.comparingInt(Photo::getDisplayOrder)).toList();
    }

    private static int nextOrder(Tour tour, List<Photo> photos) {
        int last = photos.stream().mapToInt(Photo::getDisplayOrder).max().orElse(-1);
        if (last < Integer.MAX_VALUE) return last + 1;
        tour.setPhotoOrder(ordered(tour));
        return photos.size();
    }

    private static void fields(ObjectNode request, Set<String> allowed) {
        if (request == null) throw TourUpdateException.badRequest("A JSON object is required.");
        for (var field : request.properties()) {
            if (!allowed.contains(field.getKey())) throw TourUpdateException.badRequest("Unknown or read-only photo field.");
        }
    }

    private static long photoId(JsonNode node) {
        if (!node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() <= 0) {
            throw TourUpdateException.unprocessable("Photo IDs must be positive integers.");
        }
        return node.longValue();
    }

    private static double coordinate(ObjectNode request, String name, double current) {
        if (!request.has(name)) return current;
        JsonNode node = request.get(name);
        if (!node.isNumber()) throw TourUpdateException.unprocessable(name + " must be a number from 0 to 1.");
        double value = node.doubleValue();
        if (!Double.isFinite(value) || node.decimalValue().signum() < 0
                || node.decimalValue().compareTo(java.math.BigDecimal.ONE) > 0) {
            throw TourUpdateException.unprocessable(name + " must be a number from 0 to 1.");
        }
        return value;
    }

    private static TourUpdateException invalidOrder() {
        return TourUpdateException.conflict("photoIds must contain every current photo exactly once.");
    }

    public static TourUpdateException missingPhoto() {
        return TourUpdateException.photoError(404, "Photo was not found.");
    }

    private static TourUpdateException uploadError(PhotoProcessingException e) {
        return switch (e.reason()) {
            case INVALID_IMAGE -> TourUpdateException.unprocessable("Unsupported, corrupt, or invalid photograph.");
            case LIMIT -> TourUpdateException.photoError(413, "The photograph exceeds the configured image limits.");
            case BUSY -> TourUpdateException.photoError(503, "Photo processing is busy. Try again later.");
            case UNAVAILABLE, TIMEOUT, STORAGE -> {
                LOG.log(System.Logger.Level.WARNING, "Photo processing failed: " + e.reason());
                yield TourUpdateException.photoError(503, "Photo processing is currently unavailable.");
            }
        };
    }

    public record MediaInfo(String key, String contentType, String downloadFilename) {}
}
