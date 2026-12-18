package com.gregisoft.explorer.tour.photo;

import java.io.IOException;
import java.io.InputStream;

/** Private backend storage. A bundle key identifies all four files, never a public URL. */
public interface PhotoStorage {
    default String store(long tourId, InputStream upload) {
        return storeWithMetadata(tourId, upload).key();
    }

    StoredPhoto storeWithMetadata(long tourId, InputStream upload);

    default InputStream openOriginal(String key) {
        return openMedia(key, null).stream();
    }

    default InputStream openVariant(String key, ImageProcessor.Variant variant) {
        return openMedia(key, java.util.Objects.requireNonNull(variant)).stream();
    }

    OpenMedia openMedia(String key, ImageProcessor.Variant variant);

    void delete(String key);

    record StoredPhoto(String key, ImageProcessor.ProcessedImage image, long sizeBytes, String sha256) {}

    record OpenMedia(InputStream stream, long length) implements AutoCloseable {
        @Override
        public void close() throws IOException {
            stream.close();
        }
    }
}
