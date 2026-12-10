package com.fastasyncworldedit.pnx;

import org.powernukkitx.block.Block;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Lectura de mundos Java (Anvil, archivos region/r.X.Z.mca) para convertirlos a PNX. Soporta los formatos de
 * 1.18+ (secciones en la raíz, block_states), 1.13-1.17 (Level.Sections con Palette y BlockStates) y el 1.12 y
 * anteriores (ids numéricos Blocks/Data). Los bloques se traducen con las mismas tablas que los esquemas.
 */
final class Anvil {

    /** Tamaño de sector de un archivo de región. */
    static final int SECTOR_BYTES = 4096;
    /** Chunks por archivo de región (32 x 32). */
    static final int CHUNKS_PER_REGION = 1024;
    /** DataVersion desde el que la paleta empaquetada no cruza el límite de 64 bits (Minecraft 1.16). */
    static final int NON_SPANNING_FROM = 2566;

    /** Destino de los bloques: x, z locales al chunk (0..15), y absoluta. */
    interface Sink {
        void place(int x, int y, int z, Block block);

        /** Bloque que reemplaza a los que no tienen equivalente en PNX. */
        Block fallback();

        /** Un nombre o id sin equivalente en PNX (para el informe). */
        void unknown(String key);
    }

    private static final Map<String, String> NO_STATES = Map.of();

    private Anvil() {
    }

    /** Chunk (localX, localZ) del archivo de región abierto, o null si no está generado. */
    static Map<String, Object> readChunk(RandomAccessFile region, int localX, int localZ) throws IOException {
        region.seek((long) (localX + localZ * 32) * 4);
        int location = region.readInt();
        int sector = location >>> 8;
        int sectors = location & 0xff;
        if (sector == 0 || sectors == 0) {
            return null;
        }
        region.seek((long) sector * SECTOR_BYTES);
        int length = region.readInt();
        int compression = region.readUnsignedByte();
        if (length < 1 || length > sectors * SECTOR_BYTES) {
            throw new IOException("chunk corrupto en la región");
        }
        byte[] data = new byte[length - 1];
        region.readFully(data);
        InputStream raw = new ByteArrayInputStream(data);
        InputStream decoded = switch (compression) {
            case 1 -> new GZIPInputStream(raw);
            case 2 -> new InflaterInputStream(raw);
            case 3 -> raw;
            default -> throw new IOException("compresión de chunk no soportada: " + compression);
        };
        return NbtIO.readStream(decoded);
    }

    /** Pone los bloques de un chunk en {@code sink}. El aire no se pone. */
    static void decode(Map<String, Object> root, Sink sink) {
        if (root.get("sections") instanceof List<?> sections) {
            for (Object section : sections) {
                decodeModern((Map<?, ?>) section, sink);
            }
            return;
        }
        Map<?, ?> level = root.get("Level") instanceof Map<?, ?> l ? l : root;
        int dataVersion = intValue(root.get("DataVersion"), 0);
        if (!(level.get("Sections") instanceof List<?> sections)) {
            return;
        }
        for (Object section : sections) {
            Map<?, ?> s = (Map<?, ?>) section;
            if (s.get("Palette") instanceof List<?> palette) {
                long[] states = s.get("BlockStates") instanceof long[] longs ? longs : null;
                decodePacked(s, palette, states, dataVersion < NON_SPANNING_FROM, sink);
            } else if (s.get("Blocks") instanceof byte[] blocks) {
                decodeLegacy(s, blocks, sink);
            }
        }
    }

    /** Sección de 1.18+: block_states contiene palette y data, empaquetada sin cruzar longs. */
    private static void decodeModern(Map<?, ?> section, Sink sink) {
        if (!(section.get("block_states") instanceof Map<?, ?> states)
                || !(states.get("palette") instanceof List<?> palette)) {
            return;
        }
        long[] data = states.get("data") instanceof long[] longs ? longs : null;
        decodePacked(section, palette, data, false, sink);
    }

    private static void decodePacked(Map<?, ?> section, List<?> palette, long[] states, boolean spanning, Sink sink) {
        int sectionY = byteValue(section.get("Y"));
        if (palette.isEmpty()) {
            return;
        }
        Block[] resolved = resolvePalette(palette, sink);
        if (states == null) {
            // Paleta de una sola entrada: todo el bloque es esa entrada.
            fillUniform(sectionY, resolved[0], sink);
            return;
        }
        int bits = Math.max(4, bitsFor(palette.size()));
        for (int i = 0; i < 4096; i++) {
            int index = valueAt(states, bits, i, spanning);
            Block block = index < resolved.length ? resolved[index] : null;
            if (block != null) {
                placeCell(i, sectionY, block, sink);
            }
        }
    }

    private static void decodeLegacy(Map<?, ?> section, byte[] blocks, Sink sink) {
        int sectionY = byteValue(section.get("Y"));
        byte[] data = section.get("Data") instanceof byte[] d ? d : null;
        Map<Long, Block> cache = new HashMap<>();
        for (int i = 0; i < 4096 && i < blocks.length; i++) {
            int id = blocks[i] & 0xff;
            int meta = data == null || (i >> 1) >= data.length ? 0 : ((data[i >> 1] >> ((i & 1) * 4)) & 0xf);
            if (id == 0) {
                continue;
            }
            long key = ((long) id << 4) | meta;
            Block block = cache.get(key);
            if (block == null && !cache.containsKey(key)) {
                block = Schematics.javaBlock(id, meta);
                if (block == null) {
                    sink.unknown("legacy:" + id + ":" + meta);
                    block = sink.fallback();
                }
                cache.put(key, block);
            }
            if (block != null) {
                placeCell(i, sectionY, block, sink);
            }
        }
    }

    /** Traduce las entradas de la paleta; null marca el aire. Los desconocidos usan el bloque de reparación. */
    private static Block[] resolvePalette(List<?> palette, Sink sink) {
        Block[] resolved = new Block[palette.size()];
        for (int p = 0; p < palette.size(); p++) {
            Map<?, ?> entry = (Map<?, ?>) palette.get(p);
            String name = entry.get("Name") instanceof String n ? n : "minecraft:air";
            if (isAir(name)) {
                resolved[p] = null;
                continue;
            }
            Map<String, String> properties = properties(entry.get("Properties"));
            Block block = modernBlock(name, properties);
            if (block == null) {
                sink.unknown(name);
                block = sink.fallback();
            }
            resolved[p] = block;
        }
        return resolved;
    }

    private static void fillUniform(int sectionY, Block block, Sink sink) {
        if (block == null) {
            return;
        }
        for (int i = 0; i < 4096; i++) {
            placeCell(i, sectionY, block, sink);
        }
    }

    /** Índice de celda dentro de la sección (orden y, z, x) a coordenadas del chunk. */
    private static void placeCell(int index, int sectionY, Block block, Sink sink) {
        int x = index & 15;
        int z = (index >> 4) & 15;
        int y = sectionY * 16 + (index >> 8);
        sink.place(x, y, z, block);
    }

    /** Bloque PNX de un nombre de Java y sus estados, o null si no tiene equivalente. */
    static Block modernBlock(String name, Map<String, String> properties) {
        String bare = name.startsWith("minecraft:") ? name : "minecraft:" + name;
        String picked = LegacyNames.repairFor(bare, properties);
        return picked == null ? null : RegionEditor.resolve(picked);
    }

    static boolean isAir(String name) {
        return name.equals("minecraft:air") || name.equals("minecraft:cave_air") || name.equals("minecraft:void_air");
    }

    private static Map<String, String> properties(Object value) {
        if (!(value instanceof Map<?, ?> map) || map.isEmpty()) {
            return NO_STATES;
        }
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            out.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
        }
        return out;
    }

    /** Valor de la entrada {@code index} con {@code bits} bits, cruzando o no los longs según el formato. */
    static int valueAt(long[] data, int bits, int index, boolean spanning) {
        long mask = (1L << bits) - 1;
        if (spanning) {
            long bit = (long) index * bits;
            int longIndex = (int) (bit >>> 6);
            int shift = (int) (bit & 63);
            if (longIndex >= data.length) {
                return 0;
            }
            long value = data[longIndex] >>> shift;
            if (shift + bits > 64 && longIndex + 1 < data.length) {
                value |= data[longIndex + 1] << (64 - shift);
            }
            return (int) (value & mask);
        }
        int perLong = 64 / bits;
        int longIndex = index / perLong;
        if (longIndex >= data.length) {
            return 0;
        }
        return (int) ((data[longIndex] >>> ((index % perLong) * bits)) & mask);
    }

    /** Bits necesarios para {@code size} entradas de paleta. */
    static int bitsFor(int size) {
        int bits = 0;
        while ((1 << bits) < size) {
            bits++;
        }
        return bits;
    }

    private static int intValue(Object value, int fallback) {
        return value instanceof Number n ? n.intValue() : fallback;
    }

    private static int byteValue(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
    }
}
