package com.gregisoft.explorer.tour.photo;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PhotoStorageTest {
    @TempDir Path temp;
    private static final byte[] ORIGINAL = {1, 2, 3, 4};
    private static final byte[] VARIANT = java.util.Base64.getDecoder().decode(
            "UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");

    @Test
    void preservesOriginalAndExistingBundlesAndDeletesOnlyTheRequestedBundle() throws Exception {
        var storage = storage(PhotoStorageTest::writeVariants);
        String first = storage.store(42, upload(ORIGINAL));
        String second = storage.store(42, upload(new byte[]{9}));
        assertNotEquals(first, second);
        assertTrue(first.matches("tours/42/[0-9a-f-]{36}"));
        try (var original = storage.openOriginal(first)) {
            assertArrayEquals(ORIGINAL, original.readAllBytes());
        }
        for (var variant : ImageProcessor.Variant.values()) {
            try (var output = storage.openVariant(first, variant)) {
                assertArrayEquals(VARIANT, output.readAllBytes());
            }
        }
        storage.delete(first);
        storage.delete(first);
        assertThrows(PhotoProcessingException.class, () -> storage.openOriginal(first));
        try (var original = storage.openOriginal(second)) {
            assertArrayEquals(new byte[]{9}, original.readAllBytes());
        }
        assertEmptyStaging();
    }

    @Test
    void rejectsTraversalAndIncompleteBundles() throws Exception {
        var storage = storage(PhotoStorageTest::writeVariants);
        String key = storage.store(42, upload(ORIGINAL));
        assertThrows(PhotoProcessingException.class, () -> storage.openOriginal("../" + key));
        assertThrows(PhotoProcessingException.class, () -> storage.delete(key + "/../"));
        Files.delete(temp.toRealPath().resolve(key).resolve("medium.webp"));
        assertThrows(PhotoProcessingException.class, () -> storage.openOriginal(key));
    }

    @Test
    void rejectsSymbolicLinkEscape() throws Exception {
        Path outside = Files.createDirectory(temp.resolve("outside")).toRealPath();
        try {
            Files.createSymbolicLink(temp.resolve("tours"), outside);
        } catch (IOException | UnsupportedOperationException ex) {
            Assumptions.abort("Symbolic link creation is unavailable. On Windows enable Developer Mode or use a privileged test shell.");
        }
        assertThrows(PhotoProcessingException.class,
                () -> storage(PhotoStorageTest::writeVariants).store(42, upload(ORIGINAL)));
        try (var files = Files.list(outside)) {
            assertEquals(0, files.count());
        }
        assertEmptyStaging();
    }

    @Test
    void rejectsOversizeEmptyAndPartialOutputsAndCleansStaging() throws Exception {
        var limited = storage((input, output) -> { throw new AssertionError("Should not process"); });
        assertThrows(PhotoProcessingException.class, () -> limited.store(42, upload(new byte[11])));
        assertThrows(PhotoProcessingException.class, () -> limited.store(42, upload(new byte[0])));
        for (boolean throwDuringProcessing : new boolean[]{true, false}) {
            var broken = storage((input, output) -> {
                write(output.resolve("large.webp"));
                if (throwDuringProcessing) throw new PhotoProcessingException("Failure during conversion.");
                return new ImageProcessor.ProcessedImage(ImageProcessor.Format.JPEG, 1, 1);
            });
            assertThrows(PhotoProcessingException.class, () -> broken.store(42, upload(ORIGINAL)));
            assertFalse(Files.exists(temp.resolve("tours")));
            assertEmptyStaging();
        }
    }

    @Test
    void refusesExcessConcurrentWorkAndReleasesCapacity() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var storage = storage((input, output) -> {
            entered.countDown();
            try {
                if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test timed out.");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            }
            return writeVariants(input, output);
        });
        try (var executor = Executors.newSingleThreadExecutor()) {
            var first = executor.submit(() -> storage.store(42, upload(ORIGINAL)));
            try {
                assertTrue(entered.await(10, TimeUnit.SECONDS));
                assertThrows(PhotoProcessingException.class, () -> storage.store(42, upload(ORIGINAL)));
                assertFalse(Files.exists(temp.resolve("tours")));
            } finally {
                release.countDown();
            }
            assertNotEquals(first.get(10, TimeUnit.SECONDS), storage.store(42, upload(ORIGINAL)));
        }
        assertEmptyStaging();
    }

    private PhotoStorage storage(ImageProcessor processor) {
        return new FileSystemPhotoStorage(Optional.of(temp.toString()), 10, 1, processor);
    }

    private void assertEmptyStaging() throws IOException {
        try (var files = Files.list(temp.resolve(".staging"))) {
            assertEquals(0, files.count());
        }
    }

    private static ByteArrayInputStream upload(byte[] contents) {
        return new ByteArrayInputStream(contents);
    }

    private static ImageProcessor.ProcessedImage writeVariants(Path input, Path output) {
        for (var variant : ImageProcessor.Variant.values()) write(output.resolve(variant.filename()));
        return new ImageProcessor.ProcessedImage(ImageProcessor.Format.JPEG, 1, 1);
    }

    private static void write(Path path) {
        try {
            Files.write(path, VARIANT);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
