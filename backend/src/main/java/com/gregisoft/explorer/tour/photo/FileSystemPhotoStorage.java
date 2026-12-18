package com.gregisoft.explorer.tour.photo;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;

@ApplicationScoped
public class FileSystemPhotoStorage implements PhotoStorage {
    private static final System.Logger LOG = System.getLogger(FileSystemPhotoStorage.class.getName());
    private static final Pattern KEY = Pattern.compile(
            "tours/[1-9][0-9]{0,18}/[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    private final Optional<String> rootPath;
    private final ImageProcessor processor;
    private final long maxBytes;
    private final Semaphore admission;

    @Inject
    public FileSystemPhotoStorage(
            @ConfigProperty(name = "explorer.photos.storage-root") Optional<String> rootPath,
            @ConfigProperty(name = "explorer.photos.max-original-bytes", defaultValue = "31457280") long maxBytes,
            @ConfigProperty(name = "explorer.photos.max-concurrent", defaultValue = "1") int concurrency,
            ImageProcessor processor) {
        if (maxBytes < 1 || concurrency < 1) throw new IllegalArgumentException("Invalid photo storage limits.");
        this.rootPath = rootPath;
        this.processor = processor;
        this.maxBytes = maxBytes;
        this.admission = new Semaphore(concurrency);
    }

    @Override
    public StoredPhoto storeWithMetadata(long tourId, InputStream upload) {
        if (tourId <= 0) throw new IllegalArgumentException("A positive tour ID is required.");
        if (!admission.tryAcquire()) throw new PhotoProcessingException(PhotoProcessingException.Reason.BUSY, "Photo processing is busy. Try again later.");
        try {
            Path root = root();
            Path staging = directory(root.resolve(".staging"), true);
            Path job = Files.createTempDirectory(staging, "upload-");
            try {
                Path input = job.resolve("upload");
                MessageDigest digest = sha256();
                long remaining = maxBytes;
                try (var output = new DigestOutputStream(Files.newOutputStream(input), digest)) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = upload.read(buffer)) != -1) {
                        if (count > remaining) throw new PhotoProcessingException(PhotoProcessingException.Reason.LIMIT, "The original exceeds the configured size limit.");
                        output.write(buffer, 0, count);
                        remaining -= count;
                    }
                    if (remaining == maxBytes) throw new PhotoProcessingException("The original is empty.");
                }

                Path bundle = Files.createDirectory(job.resolve("bundle"));
                var image = processor.process(input, bundle);
                Files.move(input, bundle.resolve("original." + image.format().extension()));
                completeBundle(bundle);

                String id = UUID.randomUUID().toString();
                Path tours = directory(root.resolve("tours"), true);
                Path tour = directory(tours.resolve(Long.toString(tourId)), true);
                Path target = tour.resolve(id);
                // Reserve the generated ID before the atomic move, which may replace an existing target.
                Path reservation = Files.createFile(staging.resolve("reserved-" + id));
                try {
                    if (Files.exists(target, NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(target.toString());
                    Files.move(bundle, target, ATOMIC_MOVE);
                } finally {
                    cleanup(reservation);
                }
                return new StoredPhoto("tours/" + tourId + "/" + id, image,
                        maxBytes - remaining, HexFormat.of().formatHex(digest.digest()));
            } finally {
                cleanup(job);
            }
        } catch (IOException e) {
            throw new PhotoProcessingException(PhotoProcessingException.Reason.STORAGE, "Could not store the photo bundle.", e);
        } finally {
            admission.release();
        }
    }

    @Override
    public OpenMedia openMedia(String key, ImageProcessor.Variant variant) {
        try {
            Path bundle = locate(root(), key);
            Path original = completeBundle(bundle);
            Path file = variant == null ? original : bundle.resolve(variant.filename());
            if (variant != null) RasterContainer.verifyWebp(file);
            var channel = Files.newByteChannel(file, NOFOLLOW_LINKS);
            try {
                return new OpenMedia(java.nio.channels.Channels.newInputStream(channel), channel.size());
            } catch (IOException | RuntimeException e) {
                channel.close();
                throw e;
            }
        } catch (IOException e) {
            throw new PhotoProcessingException(PhotoProcessingException.Reason.STORAGE,
                    "Could not open the complete photo bundle.", e);
        }
    }

    /** Read-only scan to be used with photo writers stopped. Never follows redirected entries. */
    public Inventory inventory(Instant olderThan) {
        try {
            Path root = root();
            var bundles = new ArrayList<BundleEntry>();
            var staging = new ArrayList<String>();
            for (Path tour : entries(root.resolve("tours"))) {
                String id = tour.getFileName().toString();
                if (!id.matches("[1-9][0-9]{0,18}")) continue;
                for (Path bundle : entries(tour)) {
                    String key = "tours/" + id + "/" + bundle.getFileName();
                    if (!KEY.matcher(key).matches()) continue;
                    boolean complete;
                    try {
                        completeBundle(directory(bundle, false));
                        complete = true;
                    } catch (IOException e) {
                        complete = false;
                    }
                    bundles.add(new BundleEntry(key, complete));
                }
            }
            for (Path entry : entries(root.resolve(".staging"))) {
                if (Files.getLastModifiedTime(entry, NOFOLLOW_LINKS).toInstant().isBefore(olderThan)) {
                    staging.add(entry.getFileName().toString());
                }
            }
            return new Inventory(List.copyOf(bundles), List.copyOf(staging));
        } catch (IOException e) {
            throw new PhotoProcessingException(PhotoProcessingException.Reason.STORAGE, "Could not scan photo storage.", e);
        }
    }

    private static List<Path> entries(Path directory) throws IOException {
        if (!Files.exists(directory, NOFOLLOW_LINKS)) return List.of();
        try (var children = Files.list(directory(directory, false))) {
            return children.sorted().toList();
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record BundleEntry(String key, boolean complete) {}
    public record Inventory(List<BundleEntry> bundles, List<String> staleStaging) {}

    @Override
    public void delete(String key) {
        try {
            Path root = root();
            Path bundle;
            try {
                bundle = locate(root, key);
            } catch (NoSuchFileException e) {
                return; // A missing bundle has already been removed.
            }
            completeBundle(bundle);
            Path job = Files.createTempDirectory(directory(root.resolve(".staging"), true), "delete-");
            try {
                Files.move(bundle, job.resolve("bundle"), ATOMIC_MOVE);
            } finally {
                deleteTree(job);
            }
        } catch (IOException e) {
            throw new PhotoProcessingException(PhotoProcessingException.Reason.STORAGE, "Could not delete the photo bundle.", e);
        }
    }

    private Path root() throws IOException {
        Path path = rootPath.map(Path::of).orElseThrow(() ->
                new PhotoProcessingException("Configure explorer.photos.storage-root as an absolute private directory."));
        if (!path.isAbsolute()) throw new PhotoProcessingException("The photo storage root must be absolute.");
        // Check ancestors as well, including Windows directory junctions.
        path = path.normalize();
        if (path.getParent() == null) throw new PhotoProcessingException("Use a dedicated photo storage directory.");
        Path current = path.getRoot();
        for (Path piece : path) current = directory(current.resolve(piece), false);
        return current;
    }

    private static Path locate(Path root, String key) throws IOException {
        if (key == null || !KEY.matcher(key).matches()) throw new PhotoProcessingException("Invalid photo bundle key.");
        Path current = root;
        for (String part : key.split("/")) current = directory(current.resolve(part), false);
        return current;
    }

    private static Path directory(Path path, boolean create) throws IOException {
        if (create) {
            try {
                Files.createDirectory(path);
            } catch (FileAlreadyExistsException e) {
                // Check the existing entry below.
            }
        }
        if (!Files.isDirectory(path, NOFOLLOW_LINKS) || !path.toRealPath().equals(path)) {
            if (!Files.exists(path, NOFOLLOW_LINKS)) throw new NoSuchFileException(path.toString());
            throw new IOException("Refusing to use a symbolic link or redirected directory.");
        }
        return path;
    }

    private static Path completeBundle(Path bundle) throws IOException {
        var originals = new ArrayList<Path>();
        try (var entries = Files.list(bundle)) {
            List<Path> paths = entries.toList();
            if (paths.size() != 4) throw new IOException("The photo bundle is incomplete.");
            for (Path entry : paths) {
                if (!Files.isRegularFile(entry, NOFOLLOW_LINKS) || Files.size(entry) == 0) {
                    throw new IOException("Invalid file in photo bundle.");
                }
            }
            for (var format : ImageProcessor.Format.values()) {
                Path candidate = bundle.resolve("original." + format.extension());
                if (paths.contains(candidate)) originals.add(candidate);
            }
            for (var variant : ImageProcessor.Variant.values()) {
                if (!paths.contains(bundle.resolve(variant.filename()))) throw new IOException("Missing photo variant.");
            }
        }
        if (originals.size() != 1) throw new IOException("Missing or ambiguous photo original.");
        return originals.getFirst();
    }

    private static void cleanup(Path path) {
        try {
            deleteTree(path);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not clean private photo staging. Reconcile staging when photo processing is stopped.", e);
        }
    }

    static void deleteTree(Path path) throws IOException {
        if (Files.isDirectory(path, NOFOLLOW_LINKS)) {
            if (!path.toRealPath().equals(path)) throw new IOException("Refusing recursive cleanup of a redirected directory.");
            try (var children = Files.newDirectoryStream(path)) {
                for (Path child : children) deleteTree(child);
            }
        }
        Files.deleteIfExists(path);
    }
}
