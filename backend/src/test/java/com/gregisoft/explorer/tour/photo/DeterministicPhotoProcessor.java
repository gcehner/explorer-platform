package com.gregisoft.explorer.tour.photo;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

@Alternative
@Priority(1)
@ApplicationScoped
public class DeterministicPhotoProcessor implements ImageProcessor {
    public static final byte[] WEBP = Base64.getDecoder().decode(
            "UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");

    @Override
    public ProcessedImage process(Path input, Path outputDirectory) {
        try {
            if (RasterContainer.inspect(input) != Format.PNG) {
                throw new PhotoProcessingException("Expected a PNG fixture.");
            }
            for (Variant variant : Variant.values()) {
                Files.write(outputDirectory.resolve(variant.filename()), WEBP);
            }
            return new ProcessedImage(Format.PNG, 1, 1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
