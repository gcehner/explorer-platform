package com.gregisoft.explorer.tour.photo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/** Explicit native check. A missing executable, profile, or fixture fails the invocation. */
public final class PhotoNativeChecks {
    public static void main(String[] args) throws Exception {
        if (args.length < 3) throw new IllegalArgumentException("Expected executable, sRGB profile and fixture directory.");
        Path samples = Path.of(args[2]).toAbsolutePath();
        Path srgbProfile = Path.of(args[1]);
        Path root = Files.createTempDirectory("explorer-photo-native-").toRealPath();
        try {
            var executable = Path.of(args[0]);
            var processor = new ImageMagickImageProcessor(Optional.of(args[0]), Optional.of(args[1]),
                    Duration.ofSeconds(90), 50_000_000, 31_457_280, 85);
            var storage = new FileSystemPhotoStorage(Optional.of(root.toString()), 31_457_280, 1, processor);
            var failures = new ArrayList<Exception>();
            Path controls = controls(root, executable);
            for (String name : List.of("control.jpg", "control.png", "control.webp", "alpha.png")) {
                run(failures, () -> verify(storage, executable, root, controls.resolve(name), srgbProfile, false));
            }
            for (String name : List.of("basic-8bit-srgb.heic", "display-p3-10bit.heic", "generic-mif1-brand.heif",
                    "large-48mp-grid.heic", "orientation-2.heic", "orientation-6.heic", "depth-map.heic",
                    "thumbnail-embedded.heic")) {
                run(failures, () -> verify(storage, executable, root, samples.resolve(name), srgbProfile, false));
            }
            for (String name : List.of("hdr-pq-10bit-bt2020.heic", "av1-image.avif", "broken-truncated.heic",
                    "image-sequence.heics", "multi-image-burst.heic")) {
                run(failures, () -> rejects(storage, root, samples.resolve(name)));
            }
            run(failures, () -> rejects(storage, root, controls.resolve("animated.webp")));
            var limited = new ImageMagickImageProcessor(Optional.of(args[0]), Optional.of(args[1]),
                    Duration.ofSeconds(90), 100, 31_457_280, 85);
            run(failures, () -> rejects(new FileSystemPhotoStorage(Optional.of(root.toString()),
                    31_457_280, 1, limited), root, controls.resolve("control.jpg")));
            if (System.getProperty("os.name").equals("Linux")) {
                run(failures, () -> verifySymlinkRejection(storage, root, controls.resolve("control.jpg")));
            }
            if (args.length == 4) {
                try (var files = Files.list(Path.of(args[3]))) {
                    for (Path original : files.filter(Files::isRegularFile).sorted().toList()) {
                        run(failures, () -> verify(storage, executable, root, original, srgbProfile, true));
                    }
                }
            }
            if (!failures.isEmpty()) throw new AssertionError(failures.size() + " native checks failed.");
        } finally {
            FileSystemPhotoStorage.deleteTree(root);
        }
    }

    private static void verify(PhotoStorage storage, Path executable, Path root, Path original, Path srgbProfile, boolean privateInput)
            throws Exception {
        long start = System.nanoTime();
        byte[] before = Files.readAllBytes(original);
        PhotoStorage.StoredPhoto stored;
        try (var input = Files.newInputStream(original)) {
            stored = storage.storeWithMetadata(1, input);
        }
        String key = stored.key();
        try {
            var image = stored.image();
            var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(before));
            if (!stored.sha256().equals(hash) || stored.sizeBytes() != before.length) {
                throw new IllegalStateException("Returned metadata differs from the original.");
            }
            if (!Files.isRegularFile(root.resolve(key).resolve("original." + image.format().extension()))) {
                throw new IllegalStateException("Validated format and original extension differ.");
            }
            try (var input = storage.openOriginal(key)) {
                if (!MessageDigest.isEqual(before, input.readAllBytes())) throw new IllegalStateException("Original differs.");
            }
            if (!MessageDigest.isEqual(before, Files.readAllBytes(original))) throw new IllegalStateException("Source changed.");
            String name = original.getFileName().toString();
            StringBuilder dimensions = new StringBuilder();
            double ratio = 0;
            for (var variant : ImageProcessor.Variant.values()) {
                Path output = root.resolve(key).resolve(variant.filename());
                RasterContainer.verifyWebp(output);
                String[] measure = ImageMagickProcess.run(executable, root, java.util.Map.of(), Duration.ofSeconds(10),
                        List.of("identify", "-format", "%w %h %[channels]", output.toString())).strip().split(" ");
                int width = Integer.parseInt(measure[0]);
                int height = Integer.parseInt(measure[1]);
                double scale = Math.min(1, (double) variant.edge() / Math.max(image.width(), image.height()));
                if (width != Math.round(image.width() * scale) || height != Math.round(image.height() * scale)) {
                    throw new IllegalStateException("Variant dimensions differ from the orientation-corrected metadata.");
                }
                if (ratio == 0) ratio = (double) width / height;
                if (Math.abs(width - height * ratio) > 2.5) throw new IllegalStateException("Variant aspect ratio changed.");
                if (name.equals("alpha.png") && !measure[2].contains("a")) {
                    throw new IllegalStateException("Alpha channel was lost.");
                }
                if (name.startsWith("orientation-") && width <= height) {
                    throw new IllegalStateException("Expected upright landscape: " + name);
                }
                dimensions.append(" ").append(width).append("x").append(height).append("/").append(Files.size(output)).append("B");
            }
            if (name.startsWith("orientation-")) verifyReference(executable, root, key,
                    List.of("-define", "heic:preserve-orientation=true", original.toString(), "-auto-orient"));
            if (name.equals("display-p3-10bit.heic")) verifyReference(executable, root, key,
                    List.of(original.toString(), "-intent", "relative", "-profile", srgbProfile.toString()));
            System.out.printf("PASS %s%s (%.2fs)%s%n", name, privateInput ? " SHA-256 verified " + hash : "",
                    (System.nanoTime() - start) / 1e9, dimensions);
        } finally {
            storage.delete(key);
        }
    }

    private static Path controls(Path root, Path executable) throws Exception {
        Path directory = Files.createDirectory(root.resolve("controls"));
        Path png = directory.resolve("control.png");
        Path alpha = directory.resolve("alpha.png");
        nativeRun(executable, root, List.of("-size", "2700x1800", "gradient:skyblue-darkgreen", png.toString()));
        nativeRun(executable, root, List.of("-size", "96x64", "gradient:transparent-red", alpha.toString()));
        for (String extension : List.of("jpg", "webp")) {
            nativeRun(executable, root, List.of(png.toString(), directory.resolve("control." + extension).toString()));
        }
        nativeRun(executable, root, List.of("-size", "32x32", "xc:red", "xc:blue", "-delay", "20",
                directory.resolve("animated.webp").toString()));
        return directory;
    }

    private static void verifyReference(Path executable, Path root, String key, List<String> referenceArguments) {
        Path output = root.resolve(key).resolve("large.webp");
        Path reference = root.resolve("reference.webp");
        var arguments = new ArrayList<>(referenceArguments);
        arguments.addAll(List.of("-strip", "-quality", "85", reference.toString()));
        nativeRun(executable, root, arguments);
        String expected = nativeRun(executable, root, List.of("identify", "-format", "%#", reference.toString()));
        String actual = nativeRun(executable, root, List.of("identify", "-format", "%#", output.toString()));
        if (!expected.equals(actual)) throw new IllegalStateException("Oriented or color-managed pixels differ from reference.");
    }

    private static String nativeRun(Path executable, Path root, List<String> arguments) {
        return ImageMagickProcess.run(executable, root, java.util.Map.of(), Duration.ofSeconds(30), arguments);
    }

    private static void verifySymlinkRejection(PhotoStorage storage, Path root, Path original) throws Exception {
        Path outside = Files.createDirectory(root.resolve("outside"));
        Path tour = root.resolve("tours/2");
        Files.createSymbolicLink(tour, outside);
        try (var upload = Files.newInputStream(original)) {
            storage.store(2, upload);
            throw new IllegalStateException("Followed a symlink outside the storage namespace.");
        } catch (PhotoProcessingException expected) {
            try (var files = Files.list(outside)) {
                if (files.findAny().isPresent()) throw new IllegalStateException("Wrote through a symbolic link.");
            }
            System.out.println("PASS rejected redirected storage directory.");
        } finally {
            Files.delete(tour);
        }
    }

    private static void rejects(PhotoStorage storage, Path root, Path source) throws Exception {
        try (var input = Files.newInputStream(source)) {
            String key = storage.store(1, input);
            storage.delete(key);
            throw new IllegalStateException("Accepted unsupported image: " + source.getFileName());
        } catch (PhotoProcessingException expected) {
            try (var staging = Files.list(root.resolve(".staging"))) {
                if (staging.findAny().isPresent()) throw new IllegalStateException("Partial output remained.");
            }
            System.out.println("PASS rejected " + source.getFileName() + ": " + expected.getMessage());
        }
    }

    private static void run(List<Exception> failures, Check check) {
        try {
            check.run();
        } catch (Exception failure) {
            failures.add(failure);
            failure.printStackTrace(System.err);
        }
    }

    private interface Check {
        void run() throws Exception;
    }
}
