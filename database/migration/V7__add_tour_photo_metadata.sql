ALTER TABLE tour_photo
    ADD COLUMN original_filename VARCHAR(255),
    ADD COLUMN original_mime_type VARCHAR(32),
    ADD COLUMN original_size_bytes BIGINT,
    ADD COLUMN original_width INTEGER,
    ADD COLUMN original_height INTEGER,
    ADD COLUMN original_sha256 VARCHAR(64),
    ADD COLUMN focal_point_x DOUBLE PRECISION NOT NULL DEFAULT 0.5,
    ADD COLUMN focal_point_y DOUBLE PRECISION NOT NULL DEFAULT 0.5,
    ADD COLUMN created_at TIMESTAMPTZ,
    ADD CONSTRAINT chk_tour_photo_focal_point CHECK (
        focal_point_x BETWEEN 0.0 AND 1.0 AND focal_point_y BETWEEN 0.0 AND 1.0
    ),
    ADD CONSTRAINT chk_tour_photo_original_metadata CHECK (
        (original_filename IS NULL AND original_mime_type IS NULL AND original_size_bytes IS NULL
            AND original_width IS NULL AND original_height IS NULL AND original_sha256 IS NULL AND created_at IS NULL)
        OR
        (original_filename IS NOT NULL AND btrim(original_filename) <> ''
            AND original_mime_type IS NOT NULL
            AND original_mime_type IN ('image/jpeg', 'image/png', 'image/webp', 'image/heic', 'image/heif')
            AND original_size_bytes IS NOT NULL AND original_size_bytes > 0
            AND original_width IS NOT NULL AND original_width > 0
            AND original_height IS NOT NULL AND original_height > 0
            AND original_sha256 IS NOT NULL AND original_sha256 ~ '^[0-9a-f]{64}$'
            AND created_at IS NOT NULL
            AND image_reference ~ ('^tours/' || tour_id || '/[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$'))
    );

CREATE UNIQUE INDEX uq_tour_photo_managed_reference
    ON tour_photo (image_reference) WHERE original_sha256 IS NOT NULL;

-- A complete reorder can swap occupied positions in one transaction.
ALTER TABLE tour_photo DROP CONSTRAINT uq_tour_photo_display_order;
ALTER TABLE tour_photo ADD CONSTRAINT uq_tour_photo_display_order
    UNIQUE (tour_id, display_order) DEFERRABLE INITIALLY DEFERRED;
