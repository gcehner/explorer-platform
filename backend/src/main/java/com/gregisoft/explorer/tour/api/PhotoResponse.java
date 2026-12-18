package com.gregisoft.explorer.tour.api;

import com.gregisoft.explorer.tour.entity.Photo;

import java.net.URI;

public record PhotoResponse(
        Long id, String imageReference, String caption, int displayOrder,
        double focalPointX, double focalPointY, Integer width, Integer height, Variants variants
) {
    public static PhotoResponse from(long tourId, Photo photo, boolean management) {
        Variants variants = photo.hasManagedMedia() ? Variants.forPhoto(tourId, photo.getId(), management) : null;
        return new PhotoResponse(photo.getId(), variants == null ? legacyUrl(photo.getImageReference()) : variants.medium(),
                photo.getCaption(), photo.getDisplayOrder(), photo.getFocalPointX(), photo.getFocalPointY(),
                photo.getOriginalWidth(), photo.getOriginalHeight(), variants);
    }

    private static String legacyUrl(String reference) {
        try {
            URI uri = URI.create(reference);
            if (("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getRawUserInfo() == null && uri.getRawQuery() == null
                    && uri.getRawFragment() == null) return reference;
        } catch (IllegalArgumentException ignored) {
            // Legacy filesystem strings are private.
        }
        return "";
    }

    public record Variants(String large, String medium, String thumbnail) {
        public static Variants forPhoto(long tourId, long photoId, boolean management) {
            String base = path(tourId, photoId, management);
            return new Variants(base + "/large", base + "/medium", base + "/thumbnail");
        }

        static String path(long tourId, long photoId, boolean management) {
            return (management ? "/api/management/tours/" : "/api/tours/") + tourId + "/photos/" + photoId;
        }
    }

    public record Cover(long id, double focalPointX, double focalPointY, Variants variants) {}
}
