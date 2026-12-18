package com.gregisoft.explorer.tour.api;

import com.gregisoft.explorer.tour.photo.ImageProcessor.Variant;
import com.gregisoft.explorer.tour.photo.PhotoProcessingException;
import com.gregisoft.explorer.tour.photo.PhotoStorage;
import com.gregisoft.explorer.tour.service.PhotoService;
import com.gregisoft.explorer.tour.service.TourUpdateException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@ApplicationScoped
public class PhotoMediaResponse {
    private final PhotoService photos;
    private final PhotoStorage storage;

    public PhotoMediaResponse(PhotoService photos, PhotoStorage storage) {
        this.photos = photos;
        this.storage = storage;
    }

    public Response media(long tourId, long photoId, String name, boolean management, boolean head) {
        try {
            Variant variant = switch (name) {
                case "large" -> Variant.LARGE;
                case "medium" -> Variant.MEDIUM;
                case "thumbnail" -> Variant.THUMBNAIL;
                case "original" -> {
                    if (!management) throw PhotoService.missingPhoto();
                    yield null;
                }
                default -> throw PhotoService.missingPhoto();
            };
            var info = photos.mediaInfo(tourId, photoId, management, variant);
            var response = Response.ok().type(info.contentType())
                    .header("Cache-Control", "no-store").header("X-Content-Type-Options", "nosniff");
            // Opening during response serialization avoids leaking a descriptor if the request is cancelled.
            // Inspect the complete bundle before returning response headers.
            try (var file = storage.openMedia(info.key(), variant)) {
                response.header("Content-Length", file.length());
            } catch (PhotoProcessingException | java.io.IOException e) {
                throw PhotoService.missingPhoto();
            }
            if (info.downloadFilename() != null) {
                String filename = URLEncoder.encode(info.downloadFilename(), StandardCharsets.UTF_8)
                        .replace("+", "%20").replace("*", "%2A");
                response.header("Content-Disposition", "attachment; filename=\"original\"; filename*=UTF-8''" + filename);
            }
            if (!head) {
                response.entity((StreamingOutput) output -> {
                    try (var file = storage.openMedia(info.key(), variant)) {
                        file.stream().transferTo(output);
                    }
                });
            }
            return response.build();
        } catch (TourUpdateException e) {
            return Response.status(e.getStatus()).type(MediaType.APPLICATION_JSON)
                    .header("Cache-Control", "no-store").entity(new ImportErrorResponse(e.getMessage())).build();
        }
    }
}
