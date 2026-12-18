package com.gregisoft.explorer.tour.photo;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.gregisoft.explorer.tour.photo.ImageProcessor.Format.*;

@ApplicationScoped
public class ImageMagickImageProcessor implements ImageProcessor {
    private static final String POLICY = "/photo-imagemagick-policy.xml";
    private static final String PROBE = "%m|%w|%h|%n|%[profiles]|%[colorspace]\\n";

    private final Optional<String> executablePath;
    private final Optional<String> profilePath;
    private final Duration timeout;
    private final long maxPixels;
    private final long maxOriginalBytes;
    private final int quality;
    private volatile boolean validated;

    @Inject
    public ImageMagickImageProcessor(
            @ConfigProperty(name = "explorer.photos.magick-executable") Optional<String> executablePath,
            @ConfigProperty(name = "explorer.photos.srgb-profile") Optional<String> profilePath,
            @ConfigProperty(name = "explorer.photos.process-timeout", defaultValue = "PT90S") Duration timeout,
            @ConfigProperty(name = "explorer.photos.max-pixels", defaultValue = "50000000") long maxPixels,
            @ConfigProperty(name = "explorer.photos.max-original-bytes", defaultValue = "31457280") long maxOriginalBytes,
            @ConfigProperty(name = "explorer.photos.webp-quality", defaultValue = "85") int quality) {
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofHours(1)) > 0
                || maxPixels < 1 || maxOriginalBytes < 1 || quality < 1 || quality > 100) {
            throw new IllegalArgumentException("Invalid ImageMagick limits or WebP quality.");
        }
        this.executablePath = executablePath;
        this.profilePath = profilePath;
        this.timeout = timeout;
        this.maxPixels = maxPixels;
        this.maxOriginalBytes = maxOriginalBytes;
        this.quality = quality;
    }

    @Override
    public ProcessedImage process(Path input, Path outputDirectory) {
        Path executable = requiredFile(executablePath, "magick-executable");
        Path profile = requiredFile(profilePath, "srgb-profile");
        try {
            if (!Files.isRegularFile(input, LinkOption.NOFOLLOW_LINKS) || Files.size(input) > maxOriginalBytes) {
                throw new PhotoProcessingException("The original is missing or exceeds the configured size limit.");
            }
            Path work = Files.createDirectory(outputDirectory.resolve("work"));
            try {
                Path policy = work.resolve("policy.xml");
                try (var source = getClass().getResourceAsStream(POLICY)) {
                    if (source == null) throw new PhotoProcessingException(PhotoProcessingException.Reason.UNAVAILABLE, "The ImageMagick policy resource is missing.");
                    Files.copy(source, policy);
                }
                Path trustedProfile = Files.copy(profile, work.resolve("srgb.icc"), StandardCopyOption.COPY_ATTRIBUTES);
                var env = Map.of("MAGICK_CONFIGURE_PATH", work.toString(),
                        "MAGICK_TEMPORARY_PATH", work.toString(), "MAGICK_OCL_DEVICE", "OFF");
                validateCapabilities(executable, work, env);
                return convert(input, outputDirectory, work, trustedProfile, executable, env);
            } finally {
                FileSystemPhotoStorage.deleteTree(work);
            }
        } catch (BufferUnderflowException | NumberFormatException e) {
            throw new PhotoProcessingException("Malformed image metadata.", e);
        } catch (IOException e) {
            throw new PhotoProcessingException(PhotoProcessingException.Reason.STORAGE,
                    "Could not read the image or write its variants.", e);
        }
    }

    private ProcessedImage convert(Path input, Path directory, Path work, Path profile, Path executable,
                           Map<String, String> env) throws IOException {
        Format detected = RasterContainer.inspect(input);
        HeifStill.Still still = detected == HEIF ? HeifStill.inspect(input, maxPixels) : null;
        var image = probe(input, executable, work, env);
        if (detected == HEIF ? image.format != HEIC && image.format != HEIF : image.format != detected) {
            throw new PhotoProcessingException("ImageMagick returned an unexpected input format.");
        }
        Format format = still == null ? image.format : still.format();
        var arguments = new ArrayList<>(List.of("-regard-warnings"));
        if (still != null) {
            arguments.addAll(List.of("-define", "heic:primary-image=true"));
            if (!still.transformed()) {
                arguments.addAll(List.of("-define", "heic:preserve-orientation=true"));
            }
            arguments.add(input.toString());
            if (!still.transformed()) arguments.add("-auto-orient");
        } else {
            arguments.addAll(List.of(input.toString(), "-auto-orient"));
        }
        if (image.icc) arguments.addAll(List.of("-intent", "relative", "-profile", profile.toString()));
        else if (Set.of("sRGB", "RGB", "Gray", "LinearGray").contains(image.colorSpace)) {
            arguments.addAll(List.of("-colorspace", "sRGB"));
        } else throw new PhotoProcessingException("An embedded color profile is required for this image color space.");
        arguments.addAll(List.of("-strip", "-quality", Integer.toString(quality),
                "-format", "%w|%h", "-write", "info:"));
        for (Variant variant : Variant.values()) {
            arguments.addAll(List.of("(", "+clone", "-resize", variant.edge() + "x" + variant.edge() + ">",
                    "-write", directory.resolve(variant.filename()).toString(), "+delete", ")"));
        }
        arguments.add("null:");
        String[] oriented = run(executable, work, env, arguments).strip().split("\\|");
        if (oriented.length != 2) throw new PhotoProcessingException(PhotoProcessingException.Reason.UNAVAILABLE, "ImageMagick returned invalid image dimensions.");
        int width = Integer.parseInt(oriented[0]);
        int height = Integer.parseInt(oriented[1]);
        for (Variant variant : Variant.values()) {
            Path output = directory.resolve(variant.filename());
            RasterContainer.verifyWebp(output);
            var result = probe(output, executable, work, env);
            double scale = Math.min(1, (double) variant.edge() / Math.max(width, height));
            int expectedWidth = Math.max(1, (int) Math.round(width * scale));
            int expectedHeight = Math.max(1, (int) Math.round(height * scale));
            if (result.format != WEBP || result.width != expectedWidth || result.height != expectedHeight) {
                throw new PhotoProcessingException(PhotoProcessingException.Reason.UNAVAILABLE, "ImageMagick returned an invalid WebP variant.");
            }
        }
        return new ProcessedImage(format, width, height);
    }

    private Probe probe(Path image, Path executable, Path work, Map<String, String> env) {
        String[] result = run(executable, work, env, List.of("identify", "-ping", "-quiet", "-format", PROBE,
                image.toString())).strip().split("\\|", -1);
        try {
            if (result.length != 6 || !result[3].equals("1")) {
                throw new PhotoProcessingException("Only a single still image is supported.");
            }
            Format format = Format.valueOf(result[0]);
            int width = Integer.parseInt(result[1]);
            int height = Integer.parseInt(result[2]);
            if (width <= 0 || height <= 0 || (long) width * height > maxPixels) {
                throw new PhotoProcessingException(PhotoProcessingException.Reason.LIMIT, "Image dimensions exceed the configured pixel limit.");
            }
            return new Probe(format, width, height, List.of(result[4].split(",")).contains("icc"), result[5]);
        } catch (IllegalArgumentException ex) {
            throw new PhotoProcessingException("Unsupported or invalid image format.", ex);
        }
    }

    private synchronized void validateCapabilities(Path executable, Path work, Map<String, String> env) {
        if (validated) return;
        String version = run(executable, work, env, List.of("-version"));
        String formats = run(executable, work, env, List.of("-list", "format"));
        String policies = run(executable, work, env, List.of("-list", "policy"));
        if (!version.startsWith("Version: ImageMagick 7.") || !version.contains("Q16-HDRI")
                || !version.matches("(?s).*Delegates[^\\r\\n]*\\blcms\\b.*")
                || !supports(formats, "HEIC", "r") || !supports(formats, "HEIF", "r")
                || !supports(formats, "JPEG", "r") || !supports(formats, "PNG", "r")
                || !supports(formats, "WEBP", "rw")
                || !policies.contains(work.toString())) {
            throw new PhotoProcessingException(PhotoProcessingException.Reason.UNAVAILABLE, "ImageMagick 7 Q16-HDRI with HEIC, JPEG, PNG, WebP, LCMS and the bundled policy is required.");
        }
        validated = true;
    }

    private static boolean supports(String formats, String format, String rights) {
        return formats.matches("(?sm).*^\\s*" + format + "\\*?\\s+" + rights + "[w+\\-]*\\s+.*");
    }

    private String run(Path executable, Path work, Map<String, String> env, List<String> args) {
        return ImageMagickProcess.run(executable, work, env, timeout, args);
    }

    private static Path requiredFile(Optional<String> value, String property) {
        if (value.isPresent()) {
            Path path = Path.of(value.get());
            if (path.isAbsolute() && Files.isRegularFile(path)) return path.normalize();
        }
        throw new PhotoProcessingException(PhotoProcessingException.Reason.UNAVAILABLE, "Configure explorer.photos." + property + " as an absolute file path.");
    }

    private record Probe(Format format, int width, int height, boolean icc, String colorSpace) {
    }
}
