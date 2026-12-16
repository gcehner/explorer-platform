package com.gregisoft.explorer.tour.photo;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class ImageMagickProcessTest {
    @Test
    void rejectsExcessiveOutputAndNonzeroExit() throws Exception {
        Process loud = start("loud");
        assertTrue(assertThrows(PhotoProcessingException.class,
                () -> ImageMagickProcess.collect(loud, Duration.ofSeconds(15))).getMessage().contains("output limit"));
        assertFalse(loud.isAlive());
        Process failure = start("fail");
        assertTrue(assertThrows(PhotoProcessingException.class,
                () -> ImageMagickProcess.collect(failure, Duration.ofSeconds(15))).getMessage().contains("exit 7"));
        assertFalse(failure.isAlive());
    }

    @Test
    void terminatesTimedOutChild() throws Exception {
        Process child = start("slow");
        assertTrue(assertThrows(PhotoProcessingException.class,
                () -> ImageMagickProcess.collect(child, Duration.ofMillis(200))).getMessage().contains("timed out"));
        assertFalse(child.isAlive());
    }

    private Process start(String action) throws Exception {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        String classes = Path.of(getClass().getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        return new ProcessBuilder(java.toString(), "-cp", classes, Child.class.getName(), action)
                .redirectErrorStream(true).start();
    }

    public static class Child {
        public static void main(String[] args) throws InterruptedException {
            switch (args[0]) {
                case "slow" -> Thread.sleep(60_000);
                case "loud" -> System.out.print("x".repeat(100_000));
                case "fail" -> System.exit(7);
                default -> throw new IllegalArgumentException();
            }
        }
    }
}
