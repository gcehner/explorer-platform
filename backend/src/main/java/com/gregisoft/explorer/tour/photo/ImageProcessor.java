package com.gregisoft.explorer.tour.photo;

import java.nio.file.Path;

/** Processes a staged input into the three variants in a private, empty directory. */
public interface ImageProcessor {
    ProcessedImage process(Path input, Path outputDirectory);

    /** Dimensions reflect the orientation-corrected full-sized still, before resizing. */
    record ProcessedImage(Format format, int width, int height) {}

    enum Format {
        JPEG("jpg", "image/jpeg"), PNG("png", "image/png"), WEBP("webp", "image/webp"),
        HEIC("heic", "image/heic"), HEIF("heif", "image/heif");

        private final String extension;
        private final String mimeType;

        Format(String extension, String mimeType) {
            this.extension = extension;
            this.mimeType = mimeType;
        }

        public String extension() {
            return extension;
        }

        public String mimeType() {
            return mimeType;
        }
    }

    enum Variant {
        LARGE("large.webp", 2560), MEDIUM("medium.webp", 1600), THUMBNAIL("thumbnail.webp", 480);

        private final String filename;
        private final int edge;

        Variant(String filename, int edge) {
            this.filename = filename;
            this.edge = edge;
        }

        public String filename() {
            return filename;
        }

        int edge() {
            return edge;
        }
    }
}
