package com.gregisoft.explorer.tour.photo;

import java.io.InputStream;

/** Private backend storage. A bundle key identifies all four files, never a public URL. */
public interface PhotoStorage {
    String store(long tourId, InputStream upload);

    InputStream openOriginal(String key);

    InputStream openVariant(String key, ImageProcessor.Variant variant);

    void delete(String key);
}
