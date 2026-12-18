package com.gregisoft.explorer.tour.api;

import com.gregisoft.explorer.tour.entity.Photo;
import com.gregisoft.explorer.tour.entity.Tour;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;

public record ManagementPhotoResponse(
        Long id, String caption, int displayOrder, double focalPointX, double focalPointY,
        PhotoResponse.Variants variants, boolean legacy,
        String originalFilename, String originalMimeType, Long originalSizeBytes,
        Integer originalWidth, Integer originalHeight, String originalSha256, OffsetDateTime createdAt,
        String originalDownloadUrl
) {
    public static ManagementPhotoResponse from(long tourId, Photo photo) {
        boolean managed = photo.hasManagedMedia();
        return new ManagementPhotoResponse(photo.getId(), photo.getCaption(), photo.getDisplayOrder(),
                photo.getFocalPointX(), photo.getFocalPointY(),
                managed ? PhotoResponse.Variants.forPhoto(tourId, photo.getId(), true) : null, !managed,
                photo.getOriginalFilename(), photo.getOriginalMimeType(), photo.getOriginalSizeBytes(),
                photo.getOriginalWidth(), photo.getOriginalHeight(), photo.getOriginalSha256(), photo.getCreatedAt(),
                managed ? PhotoResponse.Variants.path(tourId, photo.getId(), true) + "/original" : null);
    }

    public record Gallery(Long coverPhotoId, List<ManagementPhotoResponse> photos) {
        public static Gallery from(Tour tour) {
            return new Gallery(tour.getCoverPhoto() == null ? null : tour.getCoverPhoto().getId(),
                    tour.getPhotos().stream().sorted(Comparator.comparingInt(Photo::getDisplayOrder))
                            .map(photo -> ManagementPhotoResponse.from(tour.getId(), photo)).toList());
        }
    }
}
