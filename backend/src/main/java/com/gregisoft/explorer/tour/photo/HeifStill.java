package com.gregisoft.explorer.tour.photo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Inspects the primary item's properties independently of the decoder's ICC precedence. */
final class HeifStill {
    private static final Set<String> FILE_BRANDS = Set.of("heic", "heix", "hevc", "hevx", "mif1");
    private static final Set<Integer> SDR_TRANSFERS = Set.of(1, 6, 13, 14, 15);
    private static final Set<Integer> SDR_PRIMARIES = Set.of(1, 5, 6, 9, 12);

    private HeifStill() {
    }

    static Still inspect(Path input, long maxPixels) throws IOException {
        var top = readMetadata(input);
        ByteBuffer ftyp = required(top, "ftyp");
        String brand = fourcc(ftyp);
        if (!FILE_BRANDS.contains(brand)) {
            throw new PhotoProcessingException("Unsupported HEIF brand or timed sequence.");
        }

        ByteBuffer meta = required(top, "meta");
        meta.getInt();
        var children = boxes(meta);
        ByteBuffer pitm = required(children, "pitm");
        int primary = version(pitm) == 0 ? unsignedShort(pitm) : pitm.getInt();
        var itemProperties = boxes(required(children, "iprp"));
        var properties = boxes(required(itemProperties, "ipco"));
        var associated = new HashMap<Integer, Set<Integer>>();
        for (Box box : itemProperties) {
            if (box.type.equals("ipma")) readAssociations(box.payload, associated, properties.size());
        }

        var images = new HashSet<Integer>();
        images.add(primary);
        children.stream().filter(box -> box.type.equals("iref")).findFirst()
                .ifPresent(box -> readTiles(box.payload, primary, images));
        boolean codec = false;
        boolean primarySdr = false;
        boolean knownIcc = false;
        boolean transformed = false;
        for (int id : images) {
            for (int index : associated.getOrDefault(id, Set.of())) {
                Box property = properties.get(index - 1);
                if (property.type.equals("hvcC")) codec = true;
                if (property.type.equals("ispe")) {
                    ByteBuffer spatial = property.payload.duplicate();
                    spatial.getInt();
                    long width = Integer.toUnsignedLong(spatial.getInt());
                    long height = Integer.toUnsignedLong(spatial.getInt());
                    if (width == 0 || height == 0 || width > maxPixels / height) {
                        throw new PhotoProcessingException(PhotoProcessingException.Reason.LIMIT, "HEIF coded dimensions exceed the configured pixel limit.");
                    }
                }
                if (property.type.equals("av1C") || property.type.equals("vvcC")
                        || property.type.equals("avcC")) {
                    throw new PhotoProcessingException("Unsupported codec in the HEIF primary image.");
                }
                if (id == primary && property.type.equals("colr")) {
                    ByteBuffer color = property.payload.duplicate();
                    String kind = fourcc(color);
                    if (kind.equals("prof") || kind.equals("rICC")) {
                        if (!SdrColor.verifyIcc(color)) {
                            throw new PhotoProcessingException("Unsupported HEIF primary ICC profile.");
                        }
                        knownIcc = true;
                    } else if (kind.equals("nclx")) {
                        primarySdr |= isSdrColor(color);
                    } else {
                        throw new PhotoProcessingException("Unsupported HEIF primary color profile type.");
                    }
                }
                if (id == primary && Set.of("irot", "imir", "clap").contains(property.type)) transformed = true;
            }
        }
        if (!codec) throw new PhotoProcessingException("The HEIF primary image must use HEVC.");
        if (!primarySdr && !knownIcc) throw new PhotoProcessingException("The HEIF primary image has ambiguous color characteristics.");
        return new Still(brand.equals("mif1") ? ImageProcessor.Format.HEIF : ImageProcessor.Format.HEIC, transformed);
    }

    private static boolean isSdrColor(ByteBuffer color) {
        int primaries = unsignedShort(color);
        int transfer = unsignedShort(color);
        if (!SDR_TRANSFERS.contains(transfer) || !SDR_PRIMARIES.contains(primaries)) {
            throw new PhotoProcessingException("Unsupported HDR or ambiguous HEIF primary color characteristics.");
        }
        // Without an ICC profile the tested HEIF path is standard sRGB primaries/transfer.
        return primaries == 1 && transfer == 13;
    }

    private static void readAssociations(ByteBuffer data, Map<Integer, Set<Integer>> associated, int count) {
        int header = data.getInt();
        int version = header >>> 24;
        boolean wide = (header & 1) != 0;
        int entries = data.getInt();
        if (entries < 0 || entries > data.remaining() / 3) throw malformed();
        for (int entry = 0; entry < entries; entry++) {
            int id = version == 0 ? unsignedShort(data) : data.getInt();
            int size = Byte.toUnsignedInt(data.get());
            for (int i = 0; i < size; i++) {
                int index = wide ? unsignedShort(data) & 0x7fff : data.get() & 0x7f;
                if (index > count) throw malformed();
                if (index != 0) associated.computeIfAbsent(id, ignored -> new HashSet<>()).add(index);
            }
        }
    }

    private static void readTiles(ByteBuffer data, int primary, Set<Integer> images) {
        boolean wide = version(data) != 0;
        for (Box reference : boxes(data)) {
            if (!reference.type.equals("dimg")) continue;
            ByteBuffer body = reference.payload;
            int id = wide ? body.getInt() : unsignedShort(body);
            if (id != primary) continue;
            int size = unsignedShort(body);
            for (int i = 0; i < size; i++) images.add(wide ? body.getInt() : unsignedShort(body));
        }
    }

    private static List<Box> readMetadata(Path input) throws IOException {
        var result = new ArrayList<Box>();
        long remaining = Files.size(input);
        try (var data = new java.io.DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(input)))) {
            int count = 0;
            while (remaining >= 8) {
                if (++count > 8192) throw malformed();
                long size = Integer.toUnsignedLong(data.readInt());
                byte[] tag = data.readNBytes(4);
                if (tag.length != 4) throw malformed();
                String type = new String(tag, StandardCharsets.US_ASCII);
                int header = 8;
                if (size == 1) {
                    if (remaining < 16) throw malformed();
                    size = data.readLong();
                    header = 16;
                }
                if (size == 0 && header == 8) size = remaining;
                if (size < header || size > remaining) throw malformed();
                long length = size - header;
                if (type.equals("moov")) throw new PhotoProcessingException("Timed HEIF sequences are unsupported.");
                if (type.equals("ftyp") || type.equals("meta")) {
                    if (result.stream().anyMatch(box -> box.type.equals(type)) || length > 8 * 1024 * 1024) {
                        throw malformed();
                    }
                    byte[] content = data.readNBytes((int) length);
                    if (content.length != length) throw malformed();
                    result.add(new Box(type, ByteBuffer.wrap(content)));
                } else {
                    data.skipNBytes(length);
                }
                remaining -= size;
            }
        } catch (java.io.EOFException e) {
            throw malformed();
        }
        if (remaining != 0) throw malformed();
        return result;
    }

    private static List<Box> boxes(ByteBuffer content) {
        var result = new ArrayList<Box>();
        while (content.hasRemaining()) {
            int start = content.position();
            long size = Integer.toUnsignedLong(content.getInt());
            String type = fourcc(content);
            if (size == 1) size = content.getLong();
            if (size == 0) size = content.limit() - start;
            int header = content.position() - start;
            if (size < header || size > content.limit() - start || result.size() >= 8192) throw malformed();
            int end = start + (int) size;
            result.add(new Box(type, content.slice(content.position(), end - content.position()).order(ByteOrder.BIG_ENDIAN)));
            content.position(end);
        }
        return result;
    }

    private static ByteBuffer required(List<Box> boxes, String type) {
        return boxes.stream().filter(box -> box.type.equals(type)).findFirst()
                .orElseThrow(HeifStill::malformed).payload;
    }

    private static int version(ByteBuffer buffer) {
        return buffer.getInt() >>> 24;
    }

    private static int unsignedShort(ByteBuffer buffer) {
        return Short.toUnsignedInt(buffer.getShort());
    }

    private static String fourcc(ByteBuffer buffer) {
        byte[] tag = new byte[4];
        buffer.get(tag);
        return new String(tag, StandardCharsets.US_ASCII);
    }

    private static PhotoProcessingException malformed() {
        return new PhotoProcessingException("Malformed HEIF container.");
    }

    record Still(ImageProcessor.Format format, boolean transformed) {
    }

    private record Box(String type, ByteBuffer payload) {
    }
}
