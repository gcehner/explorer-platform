package com.gregisoft.explorer.tour.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.OffsetDateTime;

@Entity
@Table(
        name = "tour_photo",
        uniqueConstraints = @UniqueConstraint(columnNames = {"tour_id", "display_order"})
)
public class Photo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tour_id", nullable = false)
    private Tour tour;

    @Column(name = "image_reference", nullable = false, length = 1000)
    private String imageReference;

    @Column(name = "caption", length = 500)
    private String caption;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "original_filename", length = 255)
    private String originalFilename;
    @Column(name = "original_mime_type", length = 32)
    private String originalMimeType;
    @Column(name = "original_size_bytes")
    private Long originalSizeBytes;
    @Column(name = "original_width")
    private Integer originalWidth;
    @Column(name = "original_height")
    private Integer originalHeight;
    @Column(name = "original_sha256", length = 64)
    private String originalSha256;
    @Column(name = "created_at")
    private OffsetDateTime createdAt;
    @Column(name = "focal_point_x", nullable = false)
    private double focalPointX = 0.5;
    @Column(name = "focal_point_y", nullable = false)
    private double focalPointY = 0.5;

    protected Photo() {
        // Required by Jakarta Persistence.
    }

    public Photo(String imageReference, String caption, int displayOrder) {
        this.imageReference = requireText(imageReference, "Image reference");
        this.caption = normalize(caption);
        setDisplayOrder(displayOrder);
    }

    public Photo(String key, int order, String filename, String mimeType, long sizeBytes,
                 int width, int height, String sha256, OffsetDateTime createdAt) {
        this(key, null, order);
        this.originalFilename = filename;
        this.originalMimeType = mimeType;
        this.originalSizeBytes = sizeBytes;
        this.originalWidth = width;
        this.originalHeight = height;
        this.originalSha256 = sha256;
        this.createdAt = createdAt;
    }

    public void updateEditorialMetadata(String caption, double focalPointX, double focalPointY) {
        String normalized = normalize(caption);
        if (normalized != null && normalized.codePointCount(0, normalized.length()) > 500) {
            throw new IllegalArgumentException("Caption must not exceed 500 characters.");
        }
        if (!validFocalPoint(focalPointX) || !validFocalPoint(focalPointY)) {
            throw new IllegalArgumentException("Focal point coordinates must be finite numbers from 0 to 1.");
        }
        this.caption = normalized;
        this.focalPointX = focalPointX;
        this.focalPointY = focalPointY;
    }

    private static boolean validFocalPoint(double coordinate) {
        return Double.isFinite(coordinate) && coordinate >= 0 && coordinate <= 1;
    }

    public String getOriginalFilename() { return originalFilename; }
    public String getOriginalMimeType() { return originalMimeType; }
    public Long getOriginalSizeBytes() { return originalSizeBytes; }
    public Integer getOriginalWidth() { return originalWidth; }
    public Integer getOriginalHeight() { return originalHeight; }
    public String getOriginalSha256() { return originalSha256; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public double getFocalPointX() { return focalPointX; }
    public double getFocalPointY() { return focalPointY; }

    public boolean hasManagedMedia() { return originalSha256 != null; }

    void attachTo(Tour tour) {
        if (this.tour != null && this.tour != tour) {
            throw new IllegalStateException("A Photo cannot belong to more than one Tour.");
        }
        this.tour = tour;
    }

    void detachFrom(Tour tour) {
        if (this.tour == tour) {
            this.tour = null;
        }
    }

    void setDisplayOrder(int displayOrder) {
        if (displayOrder < 0) {
            throw new IllegalArgumentException("Photo display order must be zero or greater.");
        }
        this.displayOrder = displayOrder;
    }

    public Long getId() {
        return id;
    }

    public Tour getTour() {
        return tour;
    }

    public String getImageReference() {
        return imageReference;
    }

    public String getCaption() {
        return caption;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank.");
        }
        return value.trim();
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
