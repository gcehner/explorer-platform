package com.gregisoft.explorer.tour.photo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static com.gregisoft.explorer.tour.photo.ImageProcessor.Format.*;

final class RasterContainer {
    private static final long PNG_SIGNATURE = 0x89504e470d0a1a0aL;
    private static final Set<String> WEBP_OUTPUT = Set.of("VP8 ", "VP8L", "VP8X", "ALPH");

    static ImageProcessor.Format inspect(Path input) throws IOException {
        var data = ByteBuffer.wrap(Files.readAllBytes(input));
        if (data.remaining() < 12) throw invalid();
        if (Short.toUnsignedInt(data.getShort(0)) == 0xffd8) return JPEG;
        if (data.getLong(0) == PNG_SIGNATURE) {
            data.position(8);
            while (data.hasRemaining()) {
                int size = data.getInt();
                String type = tag(data);
                if (size < 0 || size > data.remaining() - 4) throw invalid();
                if (type.equals("acTL")) throw new PhotoProcessingException("Animated PNG is unsupported.");
                if (type.equals("cICP")
                        && (size != 4 || data.get(data.position()) != 1 || data.get(data.position() + 1) != 13)) {
                    throw new PhotoProcessingException("Unsupported HDR or ambiguous PNG color characteristics.");
                }
                data.position(data.position() + size + 4);
                if (type.equals("IEND") && !data.hasRemaining()) return PNG;
            }
            throw invalid();
        }
        if (data.getInt(0) == 0x52494646) {
            webp(data, false);
            return WEBP;
        }
        if (data.getInt(4) == 0x66747970) return HEIF;
        throw invalid();
    }

    static void verifyWebp(Path output) throws IOException {
        webp(ByteBuffer.wrap(Files.readAllBytes(output)), true);
    }

    private static void webp(ByteBuffer data, boolean optimized) {
        if (!tag(data).equals("RIFF")) throw invalid();
        data.order(ByteOrder.LITTLE_ENDIAN);
        long size = Integer.toUnsignedLong(data.getInt());
        if (size != data.limit() - 8L || !tag(data).equals("WEBP")) throw invalid();
        int images = 0;
        while (data.hasRemaining()) {
            String type = tag(data);
            long length = Integer.toUnsignedLong(data.getInt());
            long padded = length + (length & 1);
            if (padded > data.remaining() || length == 0) throw invalid();
            if (type.equals("ANIM") || type.equals("ANMF")
                    || (type.equals("VP8X") && (data.get(data.position()) & 2) != 0)) {
                throw new PhotoProcessingException("Animated WebP is unsupported.");
            }
            if (optimized && !WEBP_OUTPUT.contains(type)) {
                throw new PhotoProcessingException("Unexpected metadata or data in optimized WebP.");
            }
            if (type.equals("VP8 ") || type.equals("VP8L")) images++;
            data.position(data.position() + (int) padded);
        }
        if (images != 1) throw invalid();
    }

    private static String tag(ByteBuffer data) {
        byte[] bytes = new byte[4];
        data.get(bytes);
        return new String(bytes, StandardCharsets.US_ASCII);
    }

    private static PhotoProcessingException invalid() {
        return new PhotoProcessingException("Unsupported or corrupt image container.");
    }
}
