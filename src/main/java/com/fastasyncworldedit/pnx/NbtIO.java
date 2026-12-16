package com.fastasyncworldedit.pnx;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Lector/escritor NBT pequeño para los formatos de esquemas de Minecraft.
 * Solo implementa los tipos estándar necesarios para leer esquemas Sponge y MCEdit.
 */
final class NbtIO {

    /** Lista NBT con tipo de elemento explícito, incluso cuando está vacía. */
    record NbtList(int elementType, List<?> values) {
    }

    private static final int MAX_DEPTH = 64;
    private static final int MAX_ARRAY_LENGTH = 64_000_000;
    private static final int MAX_LIST_LENGTH = 1_000_000;

    private NbtIO() {
    }

    static Map<String, Object> read(Path file) throws IOException {
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file))) {
            raw.mark(2);
            int first = raw.read();
            int second = raw.read();
            raw.reset();
            InputStream decoded = first == 0x1f && second == 0x8b ? new GZIPInputStream(raw) : raw;
            return readStream(decoded);
        }
    }

    /** Lee un compound NBT raíz desde un stream ya descomprimido (cierra el stream). */
    static Map<String, Object> readStream(InputStream decoded) throws IOException {
        return readStream(decoded, false);
    }

    /** Lee NBT Bedrock little-endian, incluida la estructura comprimida interna de .mcstructure. */
    static Map<String, Object> readBedrockStructure(Path file) throws IOException {
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file))) {
            Map<String, Object> root = readStream(raw, true);
            int compression = root.get("compression") instanceof Number n ? n.intValue() : 0;
            if (compression == 1) {
                Object structure = root.get("structure");
                if (!(structure instanceof byte[] bytes)) {
                    throw new IOException(".mcstructure indica compresión zlib pero no contiene structure como byte array");
                }
                Map<String, Object> decoded = readStream(
                        new InflaterInputStream(new ByteArrayInputStream(bytes)), true);
                root.put("structure", decoded);
            } else if (compression != 0) {
                throw new IOException("tipo de compresión .mcstructure no soportado: " + compression);
            }
            return root;
        }
    }

    private static Map<String, Object> readStream(InputStream decoded, boolean littleEndian) throws IOException {
        try (DataInputStream in = new DataInputStream(decoded)) {
            int rootType = in.readUnsignedByte();
            if (rootType != 10) {
                throw new IOException("la raíz NBT no es un compound");
            }
            readString(in, littleEndian); // nombre de la raíz
            Object root = readPayload(in, rootType, 0, littleEndian);
            @SuppressWarnings("unchecked")
            Map<String, Object> compound = (Map<String, Object>) root;
            return compound;
        } catch (NegativeArraySizeException e) {
            throw new IOException("el archivo NBT contiene una longitud negativa", e);
        }
    }

    private static String readString(DataInputStream in, boolean littleEndian) throws IOException {
        if (!littleEndian) {
            return in.readUTF();
        }
        int length = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static short readShort(DataInputStream in, boolean littleEndian) throws IOException {
        short value = in.readShort();
        return littleEndian ? Short.reverseBytes(value) : value;
    }

    private static int readInt(DataInputStream in, boolean littleEndian) throws IOException {
        int value = in.readInt();
        return littleEndian ? Integer.reverseBytes(value) : value;
    }

    private static long readLong(DataInputStream in, boolean littleEndian) throws IOException {
        long value = in.readLong();
        return littleEndian ? Long.reverseBytes(value) : value;
    }

    static void writeGzip(Path file, Map<String, Object> root) throws IOException {
        Files.createDirectories(file.getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                new GZIPOutputStream(Files.newOutputStream(file))))) {
            out.writeByte(10);
            out.writeUTF("Schematic");
            writePayload(out, 10, root, 0);
        }
    }

    private static Object readPayload(DataInputStream in, int type, int depth, boolean littleEndian) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("NBT demasiado anidado");
        }
        return switch (type) {
            case 1 -> in.readByte();
            case 2 -> readShort(in, littleEndian);
            case 3 -> readInt(in, littleEndian);
            case 4 -> readLong(in, littleEndian);
            case 5 -> Float.intBitsToFloat(readInt(in, littleEndian));
            case 6 -> Double.longBitsToDouble(readLong(in, littleEndian));
            case 7 -> {
                int length = checkedLength(readInt(in, littleEndian), MAX_ARRAY_LENGTH, "byte array");
                byte[] value = new byte[length];
                in.readFully(value);
                yield value;
            }
            case 8 -> readString(in, littleEndian);
            case 9 -> {
                int childType = in.readUnsignedByte();
                int length = checkedLength(readInt(in, littleEndian), MAX_LIST_LENGTH, "list");
                List<Object> values = new ArrayList<>(length);
                if (childType == 0 && length != 0) {
                    throw new IOException("lista NBT inválida");
                }
                for (int i = 0; i < length; i++) {
                    values.add(readPayload(in, childType, depth + 1, littleEndian));
                }
                yield values;
            }
            case 10 -> {
                Map<String, Object> values = new LinkedHashMap<>();
                while (true) {
                    int childType = in.readUnsignedByte();
                    if (childType == 0) {
                        break;
                    }
                    if (childType < 1 || childType > 12) {
                        throw new IOException("tipo NBT desconocido: " + childType);
                    }
                    String name = readString(in, littleEndian);
                    values.put(name, readPayload(in, childType, depth + 1, littleEndian));
                }
                yield values;
            }
            case 11 -> {
                int length = checkedLength(readInt(in, littleEndian), MAX_ARRAY_LENGTH / 4, "int array");
                int[] value = new int[length];
                for (int i = 0; i < length; i++) {
                    value[i] = readInt(in, littleEndian);
                }
                yield value;
            }
            case 12 -> {
                int length = checkedLength(readInt(in, littleEndian), MAX_ARRAY_LENGTH / 8, "long array");
                long[] value = new long[length];
                for (int i = 0; i < length; i++) {
                    value[i] = readLong(in, littleEndian);
                }
                yield value;
            }
            default -> throw new IOException("tipo NBT no soportado: " + type);
        };
    }

    private static void writePayload(DataOutputStream out, int type, Object value, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("NBT demasiado anidado");
        }
        switch (type) {
            case 1 -> out.writeByte(((Number) value).byteValue());
            case 2 -> out.writeShort(((Number) value).shortValue());
            case 3 -> out.writeInt(((Number) value).intValue());
            case 4 -> out.writeLong(((Number) value).longValue());
            case 5 -> out.writeFloat(((Number) value).floatValue());
            case 6 -> out.writeDouble(((Number) value).doubleValue());
            case 7 -> {
                byte[] bytes = (byte[]) value;
                out.writeInt(bytes.length);
                out.write(bytes);
            }
            case 8 -> out.writeUTF((String) value);
            case 9 -> {
                List<?> list;
                int childType;
                if (value instanceof NbtList typed) {
                    list = typed.values();
                    childType = typed.elementType();
                } else {
                    list = (List<?>) value;
                    childType = list.isEmpty() ? 0 : typeOf(list.get(0));
                }
                if (childType < 0 || childType > 12 || (childType == 0 && !list.isEmpty())) {
                    throw new IOException("tipo de elemento inválido en lista NBT");
                }
                out.writeByte(childType);
                out.writeInt(list.size());
                for (Object item : list) {
                    if (typeOf(item) != childType) {
                        throw new IOException("lista NBT con tipos mezclados");
                    }
                    writePayload(out, childType, item, depth + 1);
                }
            }
            case 10 -> {
                @SuppressWarnings("unchecked")
                Map<String, Object> compound = (Map<String, Object>) value;
                for (Map.Entry<String, Object> entry : compound.entrySet()) {
                    int childType = typeOf(entry.getValue());
                    out.writeByte(childType);
                    out.writeUTF(entry.getKey());
                    writePayload(out, childType, entry.getValue(), depth + 1);
                }
                out.writeByte(0);
            }
            case 11 -> {
                int[] ints = (int[]) value;
                out.writeInt(ints.length);
                for (int item : ints) {
                    out.writeInt(item);
                }
            }
            case 12 -> {
                long[] longs = (long[]) value;
                out.writeInt(longs.length);
                for (long item : longs) {
                    out.writeLong(item);
                }
            }
            default -> throw new IOException("tipo NBT no soportado para escritura: " + type);
        }
    }

    private static int typeOf(Object value) throws IOException {
        if (value instanceof Byte) return 1;
        if (value instanceof Short) return 2;
        if (value instanceof Integer) return 3;
        if (value instanceof Long) return 4;
        if (value instanceof Float) return 5;
        if (value instanceof Double) return 6;
        if (value instanceof byte[]) return 7;
        if (value instanceof String) return 8;
        if (value instanceof List<?> || value instanceof NbtList) return 9;
        if (value instanceof Map<?, ?>) return 10;
        if (value instanceof int[]) return 11;
        if (value instanceof long[]) return 12;
        throw new IOException("valor NBT desconocido: " + value.getClass().getName());
    }

    private static int checkedLength(int length, int maximum, String kind) throws IOException {
        if (length < 0 || length > maximum) {
            throw new IOException(kind + " demasiado grande o inválido: " + length);
        }
        return length;
    }
}
