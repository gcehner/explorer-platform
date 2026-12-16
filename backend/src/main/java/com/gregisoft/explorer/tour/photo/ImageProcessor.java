package com.gregisoft.explorer.tour.photo;

import java.nio.file.Path;

/** Processes a staged input into the three variants in a private, empty directory. */
public interface ImageProcessor {
    Format process(Path input, Path outputDirectory);

    enum Format {
        JPEG("jpg"), PNG("png"), WEBP("webp"), HEIC("heic"), HEIF("heif");

        private final String extension;

        Format(String extension) {
            this.extension = extension;
        }

        public String extension() {
            return extension;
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
