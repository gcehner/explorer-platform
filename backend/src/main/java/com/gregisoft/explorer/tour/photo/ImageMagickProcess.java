package com.gregisoft.explorer.tour.photo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class ImageMagickProcess {
    private static final int OUTPUT_LIMIT = 32 * 1024;

    private ImageMagickProcess() {
    }

    static String run(Path executable, Path directory, Map<String, String> environment,
                      Duration timeout, List<String> arguments) {
        var command = new ArrayList<String>(arguments.size() + 1);
        command.add(executable.toString());
        command.addAll(arguments);
        var builder = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true);
        builder.environment().keySet().removeIf(key -> key.startsWith("MAGICK_") || key.startsWith("LIBHEIF_"));
        builder.environment().putAll(environment);
        try {
            return collect(builder.start(), timeout);
        } catch (IOException e) {
            throw new PhotoProcessingException(PhotoProcessingException.Reason.UNAVAILABLE, "Could not start the configured ImageMagick executable.", e);
        }
    }

    static String collect(Process process, Duration timeout) {
        try {
            process.getOutputStream().close();
            try (var stream = process.getInputStream()) {
                var output = new FutureTask<>(() -> stream.readNBytes(OUTPUT_LIMIT + 1));
                var reader = Thread.ofVirtual().start(output);
                try {
                    long start = System.nanoTime();
                    byte[] data = output.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
                    if (data.length > OUTPUT_LIMIT) {
                        throw new PhotoProcessingException("ImageMagick exceeded its diagnostic output limit.");
                    }
                    long remaining = timeout.toNanos() - (System.nanoTime() - start);
                    if (!process.waitFor(Math.max(0, remaining), TimeUnit.NANOSECONDS)) {
                        throw new TimeoutException();
                    }
                    String report = new String(data, StandardCharsets.UTF_8);
                    if (process.exitValue() != 0) {
                        throw new PhotoProcessingException("ImageMagick rejected the image or failed to process it (exit "
                                + process.exitValue() + ").", new IOException(report.strip()));
                    }
                    return report;
                } finally {
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                    if (process.isAlive()) {
                        process.destroyForcibly();
                        try {
                            process.waitFor(5, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    reader.interrupt();
                }
            }
        } catch (TimeoutException e) {
            throw new PhotoProcessingException(PhotoProcessingException.Reason.TIMEOUT, "ImageMagick timed out.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PhotoProcessingException(PhotoProcessingException.Reason.UNAVAILABLE, "ImageMagick processing was interrupted.", e);
        } catch (IOException | ExecutionException e) {
            process.destroyForcibly();
            throw new PhotoProcessingException("Could not read ImageMagick output.", e);
        }
    }
}
