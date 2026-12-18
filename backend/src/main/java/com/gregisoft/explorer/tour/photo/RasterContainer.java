package com.gregisoft.explorer.tour.photo;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static com.gregisoft.explorer.tour.photo.ImageProcessor.Format.*;

final class RasterContainer {
    private static final long PNG_SIGNATURE = 0x89504e470d0a1a0aL;
    private static final int RIFF = 0x52494646;
    private static final int WEBP_TAG = 0x57454250;
    private static final Set<Integer> WEBP_OUTPUT = Set.of(0x56503820, 0x5650384c, 0x56503858, 0x414c5048);

    static ImageProcessor.Format inspect(Path input) throws IOException {
        try (var stream = open(input)) {
            long header = stream.readLong();
            if ((header >>> 48) == 0xffd8) return JPEG;
            if (header == PNG_SIGNATURE) {
                png(stream, Files.size(input) - 8);
                return PNG;
            }
            if ((int) (header >>> 32) == RIFF) {
                webp(stream, (int) header, Files.size(input), false);
                return WEBP;
            }
            if ((int) header == 0x66747970) return HEIF; // ftyp
            throw invalid();
        } catch (java.io.EOFException e) {
            throw invalid();
        }
    }

    static void verifyWebp(Path output) throws IOException {
        try (var stream = open(output)) {
            if (stream.readInt() != RIFF) throw invalid();
            webp(stream, stream.readInt(), Files.size(output), true);
        } catch (java.io.EOFException e) {
            throw invalid();
        }
    }

    private static void png(DataInputStream data, long remaining) throws IOException {
        while (remaining >= 12) {
            long size = Integer.toUnsignedLong(data.readInt());
            int type = data.readInt();
            if (size > remaining - 12) throw invalid();
            if (type == 0x6163544c) throw new PhotoProcessingException("Animated PNG is unsupported."); // acTL
            if (type == 0x63494350) { // cICP
                if (size != 4 || data.readUnsignedByte() != 1 || data.readUnsignedByte() != 13) {
                    throw new PhotoProcessingException("Unsupported HDR or ambiguous PNG color characteristics.");
                }
                data.skipNBytes(6); // Remaining fields and CRC
            } else {
                data.skipNBytes(size + 4);
            }
            remaining -= 12 + size;
            if (type == 0x49454e44 && remaining == 0 && size == 0) return; // IEND
        }
        throw invalid();
    }

    private static void webp(DataInputStream data, int length, long fileSize, boolean optimized) throws IOException {
        long size = Integer.toUnsignedLong(Integer.reverseBytes(length));
        if (size != fileSize - 8 || data.readInt() != WEBP_TAG) throw invalid();
        long remaining = size - 4;
        int images = 0;
        while (remaining >= 8) {
            int type = data.readInt();
            long chunkLength = Integer.toUnsignedLong(Integer.reverseBytes(data.readInt()));
            long padded = chunkLength + (chunkLength & 1);
            if (padded > remaining - 8 || chunkLength == 0) throw invalid();
            if (type == 0x414e494d || type == 0x414e4d46) { // ANIM, ANMF
                throw new PhotoProcessingException("Animated WebP is unsupported.");
            }
            if (type == 0x56503858) { // VP8X
                if ((data.readUnsignedByte() & 2) != 0) {
                    throw new PhotoProcessingException("Animated WebP is unsupported.");
                }
                data.skipNBytes(padded - 1);
            } else {
                data.skipNBytes(padded);
            }
            if (optimized && !WEBP_OUTPUT.contains(type)) {
                throw new PhotoProcessingException("Unexpected metadata or data in optimized WebP.");
            }
            if (type == 0x56503820 || type == 0x5650384c) images++; // VP8, VP8L
            remaining -= padded + 8;
        }
        if (remaining != 0 || images != 1) throw invalid();
    }

    private static DataInputStream open(Path path) throws IOException {
        return new DataInputStream(new BufferedInputStream(Files.newInputStream(path)));
    }

    private static PhotoProcessingException invalid() {
        return new PhotoProcessingException("Unsupported or corrupt image container.");
    }
}
