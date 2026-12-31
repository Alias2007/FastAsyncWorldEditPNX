package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Lectura y escritura de esquemas NBT:
 * - .schematic: formato clásico MCEdit/WorldEdit (Alpha).
 * - .schem: formato Sponge v2/v3.
 *
 * El formato Sponge conserva identificadores y estados que expone el adaptador. El formato MCEdit
 * clásico solo puede representar IDs/metadatos legacy y puede requerir sustituciones.
 */
public final class Schematics {

    public static final String EXTENSION = ".schematic";
    public static final String SPONGE_EXTENSION = ".schem";
    public static final String BEDROCK_EXTENSION = ".mcstructure";

    private static final String FOLDER = "schematic";
    private static final int MAX_PALETTE = 65_536;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    static final String[] LEGACY_COLORS = {
            "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
    };
    static final Map<Integer, String> LEGACY_TO_MODERN = createLegacyMap();
    private static final Map<String, Integer> MODERN_TO_LEGACY = createReverseLegacyMap();

    private Schematics() {
    }

    public record LoadResult(Clipboard.Clip clip, long repaired, List<String> unknownIds, String format) {
    }

    public record SaveResult(long replacedWithStone) {
    }

    public static boolean isValidName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    /** Carpeta externa de esquemas, dentro de la carpeta de datos del plugin. */
    public static Path folder(File pluginDataFolder) {
        return new File(pluginDataFolder, FOLDER).toPath();
    }

    /** Ruta que se usa al guardar: siempre el formato clásico .schematic. */
    public static Path file(File pluginDataFolder, String name) {
        return folder(pluginDataFolder).resolve(name + EXTENSION);
    }

    public static Path spongeFile(File pluginDataFolder, String name) {
        return folder(pluginDataFolder).resolve(name + SPONGE_EXTENSION);
    }

    public static Path bedrockFile(File pluginDataFolder, String name) {
        return folder(pluginDataFolder).resolve(name + BEDROCK_EXTENSION);
    }

    /** Nombres de archivo (con extensión), ordenados y sin duplicados. */
    public static List<String> list(File pluginDataFolder) throws IOException {
        Path dir = folder(pluginDataFolder);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        try (var stream = Files.list(dir)) {
            stream.map(p -> p.getFileName().toString())
                    .filter(n -> n.toLowerCase(Locale.ROOT).endsWith(EXTENSION)
                            || n.toLowerCase(Locale.ROOT).endsWith(SPONGE_EXTENSION)
                            || n.toLowerCase(Locale.ROOT).endsWith(BEDROCK_EXTENSION))
                    .forEach(names::add);
        }
        return new ArrayList<>(names);
    }

    /**
     * Guarda en el formato indicado por la extensión: .schem (Sponge v2) o .schematic (MCEdit).
     * Para conservar bloques modernos debe preferirse .schem.
     */
    public static SaveResult save(Path file, Clipboard.Clip clip) throws IOException {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(SPONGE_EXTENSION)) {
            return saveSponge(file, clip);
        }
        if (!name.endsWith(EXTENSION)) {
            throw new IOException("extensión no compatible; usa .schem o .schematic");
        }
        validateDimensions(clip.sizeX(), clip.sizeY(), clip.sizeZ(), true);
        byte[] blocks = new byte[(int) clip.volume()];
        byte[] data = new byte[blocks.length];
        long replaced = 0;

        // El orden clásico de MCEdit es X rápido, luego Z y finalmente Y.
        int index = 0;
        for (int y = 0; y < clip.sizeY(); y++) {
            for (int z = 0; z < clip.sizeZ(); z++) {
                for (int x = 0; x < clip.sizeX(); x++) {
                    Blk block = clip.blockAt((x * clip.sizeY() + y) * clip.sizeZ() + z);
                    int legacyId = block == null ? 0 : toLegacyId(block.id());
                    int legacyData = block == null ? 0 : toLegacyData(block.id());
                    if (block != null && legacyId < 0) {
                        legacyId = 1;
                        legacyData = 0;
                        replaced++;
                    }
                    blocks[index] = (byte) (legacyId & 0xff);
                    data[index] = (byte) (legacyData & 0xff);
                    index++;
                }
            }
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("Materials", "Alpha");
        root.put("Width", (short) clip.sizeX());
        root.put("Height", (short) clip.sizeY());
        root.put("Length", (short) clip.sizeZ());
        root.put("Blocks", blocks);
        root.put("Data", data);
        root.put("Entities", new NbtIO.NbtList(10, List.of()));
        root.put("TileEntities", new NbtIO.NbtList(10, List.of()));
        root.put("WEOffsetX", clip.offX());
        root.put("WEOffsetY", clip.offY());
        root.put("WEOffsetZ", clip.offZ());
        NbtIO.writeGzip(file, root);
        return new SaveResult(replaced);
    }

    /** Escribe un Sponge Schematic v2 con paleta y BlockData VarInt. */
    public static SaveResult saveSponge(Path file, Clipboard.Clip clip) throws IOException {
        validateDimensions(clip.sizeX(), clip.sizeY(), clip.sizeZ(), false);
        Map<String, Integer> palette = new LinkedHashMap<>();
        int[] indices = new int[(int) clip.volume()];
        int index = 0;
        for (int y = 0; y < clip.sizeY(); y++) {
            for (int z = 0; z < clip.sizeZ(); z++) {
                for (int x = 0; x < clip.sizeX(); x++) {
                    Blk block = clip.blockAt((x * clip.sizeY() + y) * clip.sizeZ() + z);
                    String state = blockStateString(block);
                    Integer paletteIndex = palette.get(state);
                    if (paletteIndex == null) {
                        paletteIndex = palette.size();
                        palette.put(state, paletteIndex);
                    }
                    indices[index++] = paletteIndex;
                }
            }
        }
        if (palette.size() > MAX_PALETTE) {
            throw new IOException("la paleta Sponge supera " + MAX_PALETTE + " bloques distintos");
        }
        byte[] encoded = encodeVarInts(indices);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("Version", 2);
        root.put("DataVersion", 0);
        root.put("Width", (short) clip.sizeX());
        root.put("Height", (short) clip.sizeY());
        root.put("Length", (short) clip.sizeZ());
        root.put("Offset", new int[]{clip.offX(), clip.offY(), clip.offZ()});
        root.put("Palette", new LinkedHashMap<>(palette));
        root.put("BlockData", encoded);
        root.put("BlockEntities", new NbtIO.NbtList(10, List.of()));
        root.put("Entities", new NbtIO.NbtList(10, List.of()));
        root.put("Metadata", new LinkedHashMap<String, Object>());
        NbtIO.writeGzip(file, root);
        return new SaveResult(0);
    }

    private static String blockStateString(Blk block) {
        if (block == null) return "minecraft:air";
        String id = block.id();
        if (id == null || id.isBlank()) id = "minecraft:air";
        if (!id.contains(":")) id = "minecraft:" + id;
        Map<String, String> states = block.states();
        if (states == null || states.isEmpty()) return id;
        StringBuilder result = new StringBuilder(id).append('[');
        boolean first = true;
        for (Map.Entry<String, String> entry : new java.util.TreeMap<>(states).entrySet()) {
            if (!first) result.append(',');
            result.append(entry.getKey()).append('=').append(entry.getValue());
            first = false;
        }
        return result.append(']').toString();
    }

    private static byte[] encodeVarInts(int[] values) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (int value : values) {
            if (value < 0) throw new IOException("índice de paleta negativo");
            int remaining = value;
            while ((remaining & ~0x7f) != 0) {
                out.write((remaining & 0x7f) | 0x80);
                remaining >>>= 7;
            }
            out.write(remaining);
        }
        return out.toByteArray();
    }

    /**
     * Carga el formato por su estructura NBT, no solo por la extensión.
     * Acepta MCEdit .schematic y Sponge .schem v2/v3 (comprimidos o NBT sin comprimir).
     */
    public static LoadResult load(Path file, Blk fallback) throws IOException {
        String fileName = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".mcstructure")) {
            return loadBedrock(NbtIO.readBedrockStructure(file));
        }
        Map<String, Object> root = NbtIO.read(file);
        // Sponge v3 especifica un compound "Schematic" dentro del compound NBT raíz.
        // También aceptamos los archivos comunes cuyo compound de datos es la propia raíz.
        Map<String, Object> nestedSchematic = compound(root.get("Schematic"));
        if (nestedSchematic != null) {
            root = nestedSchematic;
        }
        if (root.get("Blocks") instanceof byte[] && root.containsKey("Width")) {
            Object materials = root.get("Materials");
            if (materials instanceof String name && !"Alpha".equalsIgnoreCase(name)) {
                throw new IOException("el .schematic clásico debe usar Materials=Alpha");
            }
            return loadMcEdit(root, fallback);
        }

        Map<String, Object> spongeBlocks = compound(root.get("Blocks"));
        Map<String, Object> palette = compound(root.get("Palette"));
        if (palette == null) {
            palette = compound(root.get("BlockPalette"));
        }
        Object blockData = root.get("BlockData");
        if (spongeBlocks != null) {
            if (palette == null) {
                palette = compound(spongeBlocks.get("Palette"));
            }
            if (palette == null) {
                palette = compound(spongeBlocks.get("BlockPalette"));
            }
            blockData = spongeBlocks.get("Data");
        }
        if (palette != null && blockData instanceof byte[] bytes) {
            return loadSponge(root, palette, bytes, fallback);
        }
        throw new IOException("NBT no reconocido: no es un .schematic MCEdit ni un .schem Sponge v2/v3");
    }

    /**
     * Importa estructuras Bedrock .mcstructure (NBT little-endian + zlib interno).
     * Lee la paleta y el primer layer de block_indices. Los estados se usan para resolver
     * variantes Bedrock; si no existe equivalencia, se preservan como PortableBlk.
     */
    private static LoadResult loadBedrock(Map<String, Object> root) throws IOException {
        Map<String, Object> structure = compound(root.get("structure"));
        if (structure == null) throw new IOException(".mcstructure no contiene structure");
        int[] size = readIntVector(structure.get("size"), "size");
        if (size.length < 3) throw new IOException(".mcstructure size debe tener 3 valores");
        int sx = size[0], sy = size[1], sz = size[2];
        long volume = validateDimensions(sx, sy, sz, false);

        Map<String, Object> paletteRoot = compound(structure.get("palette"));
        Map<String, Object> defaultPalette = paletteRoot == null ? null : compound(paletteRoot.get("default"));
        Object rawPalette = defaultPalette == null ? null : defaultPalette.get("block_palette");
        if (!(rawPalette instanceof List<?> entries) || entries.isEmpty()) {
            throw new IOException(".mcstructure no contiene palette.default.block_palette");
        }

        List<Blk> palette = new ArrayList<>();
        palette.add(null);
        boolean[] unresolved = new boolean[entries.size()];
        List<String> unknown = new ArrayList<>();
        long repaired = 0;
        for (int i = 0; i < entries.size(); i++) {
            Map<String, Object> entry = compound(entries.get(i));
            if (entry == null) throw new IOException("entrada inválida en block_palette: " + i);
            String name = entry.get("name") instanceof String value ? value : "minecraft:unknown";
            Map<String, String> states = stringStates(compound(entry.get("states")));
            Blk resolved = resolveBedrock(name, states);
            if (resolved == null) {
                resolved = new PortableBlk(name, states);
                unresolved[i] = true;
                if (!unknown.contains(name)) unknown.add(name);
            }
            palette.add(resolved);
        }

        Object rawIndices = structure.get("block_indices");
        if (!(rawIndices instanceof List<?> layers) || layers.isEmpty()) {
            throw new IOException(".mcstructure no contiene block_indices");
        }
        int[] indices = readIntVector(layers.get(0), "block_indices[0]");
        if (indices.length < volume) {
            throw new IOException("block_indices incompleto: " + indices.length + " de " + volume);
        }
        Clipboard.Cells cells = Clipboard.Cells.of((int) volume, palette.size());
        int cursor = 0;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int paletteIndex = indices[cursor++];
                    if (paletteIndex < 0) {
                        cells.set((x * sy + y) * sz + z, 0);
                        continue;
                    }
                    if (paletteIndex >= entries.size()) {
                        throw new IOException("block_indices contiene índice fuera de paleta: " + paletteIndex);
                    }
                    if (unresolved[paletteIndex]) repaired++;
                    cells.set((x * sy + y) * sz + z, paletteIndex + 1);
                }
            }
        }
        return new LoadResult(new Clipboard.Clip(sx, sy, sz, 0, 0, 0,
                palette.toArray(new Blk[0]), cells), repaired, List.copyOf(unknown), "Bedrock .mcstructure");
    }

    private static Blk resolveBedrock(String name, Map<String, String> states) {
        String direct = RegionEditor.canonicalId(name);
        if (direct != null) {
            Blk block = RegionEditor.resolve(direct);
            if (block != null) return block;
        }
        for (String candidate : LegacyNames.bedrockCandidates(name, states)) {
            Blk block = RegionEditor.resolve(candidate);
            if (block != null) return block;
        }
        return null;
    }

    private static Map<String, String> stringStates(Map<String, Object> source) {
        if (source == null || source.isEmpty()) return Map.of();
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            result.put(entry.getKey(), String.valueOf(entry.getValue()));
        }
        return result;
    }

    private static int[] readIntVector(Object value, String name) throws IOException {
        if (value instanceof int[] ints) return ints;
        if (value instanceof List<?> list) {
            int[] result = new int[list.size()];
            for (int i = 0; i < list.size(); i++) {
                if (!(list.get(i) instanceof Number number)) {
                    throw new IOException(name + " contiene un valor que no es número");
                }
                result[i] = number.intValue();
            }
            return result;
        }
        throw new IOException(name + " no es una lista de enteros");
    }

    private static LoadResult loadMcEdit(Map<String, Object> root, Blk fallback) throws IOException {
        int sx = number(root.get("Width"), "Width");
        int sy = number(root.get("Height"), "Height");
        int sz = number(root.get("Length"), "Length");
        long volume = validateDimensions(sx, sy, sz, false);
        byte[] source = byteArray(root.get("Blocks"), "Blocks");
        if (source.length < volume) {
            throw new IOException("el array Blocks está incompleto: " + source.length + " de " + volume);
        }
        byte[] blockData = root.get("Data") instanceof byte[] bytes ? bytes : new byte[0];
        byte[] addBlocks = root.get("AddBlocks") instanceof byte[] bytes ? bytes : null;
        int offX = optionalNumber(root.get("WEOffsetX"), 0);
        int offY = optionalNumber(root.get("WEOffsetY"), 0);
        int offZ = optionalNumber(root.get("WEOffsetZ"), 0);

        // Primera pasada: cuántas combinaciones id+metadato distintas hay, para que el índice tenga el ancho justo.
        int total = (int) volume;
        boolean[] seen = new boolean[1 << 16];
        int distinct = 0;
        for (int i = 0; i < total; i++) {
            int key = legacyKey(source, addBlocks, blockData, i);
            if (!seen[key]) {
                seen[key] = true;
                distinct++;
            }
        }
        Clipboard.Cells cells = Clipboard.Cells.of(total, distinct + 1);
        List<Blk> palette = new ArrayList<>();
        palette.add(null);
        int[] slotByKey = new int[1 << 16];
        boolean[] unresolved = new boolean[1 << 16];
        List<String> unknown = new ArrayList<>();
        long repaired = 0;
        int index = 0;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int key = legacyKey(source, addBlocks, blockData, index);
                    if (slotByKey[key] == 0) {
                        int id = key >> 4;
                        int metadata = key & 0x0f;
                        Blk resolved = resolveJava(id, metadata);
                        if (resolved == null) {
                            String unknownId = "legacy:" + id + ":" + metadata;
                            if (!unknown.contains(unknownId)) unknown.add(unknownId);
                            String preserved = LegacyNames.javaLegacyState(id, metadata);
                            resolved = new PortableBlk(preserved == null ? "legacy:" + id : preserved,
                                    Map.of(), id, metadata);
                            unresolved[key] = true;
                        }
                        palette.add(resolved);
                        slotByKey[key] = palette.size() - 1;
                    }
                    if (unresolved[key]) {
                        repaired++;
                    }
                    cells.set((x * sy + y) * sz + z, slotByKey[key]);
                    index++;
                }
            }
        }
        return new LoadResult(new Clipboard.Clip(sx, sy, sz, offX, offY, offZ,
                palette.toArray(new Blk[0]), cells),
                repaired, List.copyOf(unknown), "MCEdit .schematic");
    }

    /** Clave de 16 bits (id de 12 bits + metadato de 4) de la celda con índice lineal {@code index}. */
    private static int legacyKey(byte[] source, byte[] addBlocks, byte[] blockData, int index) {
        int id = source[index] & 0xff;
        if (addBlocks != null && (index >> 1) < addBlocks.length) {
            int packed = addBlocks[index >> 1] & 0xff;
            int high = (index & 1) == 0 ? packed & 0x0f : (packed >>> 4) & 0x0f;
            id |= high << 8;
        }
        int metadata = index < blockData.length ? blockData[index] & 0x0f : 0;
        return (id << 4) | metadata;
    }

    private static LoadResult loadSponge(Map<String, Object> root, Map<String, Object> palette,
            byte[] encoded, Blk fallback) throws IOException {
        int sx = unsignedDimension(root.get("Width"), "Width");
        int sy = unsignedDimension(root.get("Height"), "Height");
        int sz = unsignedDimension(root.get("Length"), "Length");
        long volume = validateDimensions(sx, sy, sz, false);
        if (palette.isEmpty() || palette.size() > MAX_PALETTE) {
            throw new IOException("paleta Sponge vacía o demasiado grande");
        }

        int maxPaletteIndex = -1;
        for (Object paletteValue : palette.values()) {
            int paletteIndex = number(paletteValue, "índice de Palette");
            if (paletteIndex < 0 || paletteIndex >= MAX_PALETTE) {
                throw new IOException("índice de Palette fuera de rango: " + paletteIndex);
            }
            maxPaletteIndex = Math.max(maxPaletteIndex, paletteIndex);
        }
        String[] ids = new String[maxPaletteIndex + 1];
        String[] keys = new String[maxPaletteIndex + 1];
        for (Map.Entry<String, Object> entry : palette.entrySet()) {
            int paletteIndex = number(entry.getValue(), "índice de Palette");
            if (ids[paletteIndex] != null) {
                throw new IOException("índice de Palette duplicado: " + paletteIndex);
            }
            ids[paletteIndex] = normalizeBlockState(entry.getKey());
            keys[paletteIndex] = entry.getKey();
        }

        int[] offset = readOffset(root);
        // Cada entrada de la paleta del archivo se resuelve una sola vez. En el portapapeles el índice 0 es vacío,
        // así que la entrada del archivo i se guarda como slotByPaletteIndex[i].
        Clipboard.Cells cells = Clipboard.Cells.of((int) volume, ids.length + 1);
        List<Blk> clipPalette = new ArrayList<>();
        clipPalette.add(null);
        List<String> unknown = new ArrayList<>();
        long repaired = 0;
        int[] cursor = {0};
        int[] slotByPaletteIndex = new int[ids.length];
        boolean[] unresolved = new boolean[ids.length];

        // Sponge almacena los bloques con X rápido, luego Z y finalmente Y.
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int paletteIndex = readVarInt(encoded, cursor);
                    if (paletteIndex < 0 || paletteIndex >= ids.length || ids[paletteIndex] == null) {
                        throw new IOException("BlockData contiene un índice de paleta inválido: " + paletteIndex);
                    }
                    if (slotByPaletteIndex[paletteIndex] == 0) {
                        String id = ids[paletteIndex];
                        Blk resolved = resolveSponge(keys[paletteIndex]);
                        if (resolved == null) {
                            if (!unknown.contains(id)) unknown.add(id);
                            resolved = new PortableBlk(id, LegacyNames.stateMap(keys[paletteIndex]));
                            unresolved[paletteIndex] = true;
                        }
                        clipPalette.add(resolved);
                        slotByPaletteIndex[paletteIndex] = clipPalette.size() - 1;
                    }
                    if (unresolved[paletteIndex]) {
                        repaired++;
                    }
                    cells.set((x * sy + y) * sz + z, slotByPaletteIndex[paletteIndex]);
                }
            }
        }
        if (cursor[0] != encoded.length) {
            throw new IOException("BlockData tiene bytes sobrantes o datos mal formados");
        }
        return new LoadResult(new Clipboard.Clip(sx, sy, sz, offset[0], offset[1], offset[2],
                clipPalette.toArray(new Blk[0]), cells), repaired, List.copyOf(unknown), "Sponge .schem");
    }

    private static int readVarInt(byte[] data, int[] cursor) throws IOException {
        int result = 0;
        int shift = 0;
        while (shift < 35) {
            if (cursor[0] >= data.length) {
                throw new IOException("BlockData terminó antes de completar el volumen");
            }
            int value = data[cursor[0]++] & 0xff;
            result |= (value & 0x7f) << shift;
            if ((value & 0x80) == 0) {
                return result;
            }
            shift += 7;
        }
        throw new IOException("VarInt demasiado largo en BlockData");
    }

    private static String normalizeBlockState(String paletteName) {
        String id = paletteName;
        int stateStart = id.indexOf('[');
        if (stateStart >= 0) {
            id = id.substring(0, stateStart);
        }
        if (!id.contains(":")) {
            id = "minecraft:" + id;
        }
        return id;
    }

    private static int[] readOffset(Map<String, Object> root) {
        Object value = root.get("Offset");
        if (value instanceof int[] ints && ints.length >= 3) {
            return new int[]{ints[0], ints[1], ints[2]};
        }
        if (value instanceof List<?> list && list.size() >= 3
                && list.get(0) instanceof Number && list.get(1) instanceof Number && list.get(2) instanceof Number) {
            return new int[]{((Number) list.get(0)).intValue(), ((Number) list.get(1)).intValue(),
                    ((Number) list.get(2)).intValue()};
        }
        return new int[]{
                optionalNumber(root.get("WEOffsetX"), 0),
                optionalNumber(root.get("WEOffsetY"), 0),
                optionalNumber(root.get("WEOffsetZ"), 0)
        };
    }

    private static long validateDimensions(int sx, int sy, int sz, boolean classicShorts) throws IOException {
        if (sx <= 0 || sy <= 0 || sz <= 0) {
            throw new IOException("dimensiones del esquema inválidas: " + sx + "x" + sy + "x" + sz);
        }
        if (classicShorts && (sx > Short.MAX_VALUE || sy > Short.MAX_VALUE || sz > Short.MAX_VALUE)) {
            throw new IOException("el formato .schematic clásico admite como máximo 32767 por dimensión");
        }
        // Sponge guarda Width/Height/Length como unsigned short: más de 65535 se truncaría al escribir.
        if (!classicShorts && (sx > 65_535 || sy > 65_535 || sz > 65_535)) {
            throw new IOException("el formato .schem admite como máximo 65535 por dimensión");
        }
        long volume = (long) sx * sy * sz;
        if (volume > RegionEditor.SCHEM_MAX_VOLUME) {
            throw new IOException("el esquema tiene " + volume + " bloques; el máximo es " + RegionEditor.SCHEM_MAX_VOLUME);
        }
        return volume;
    }

    private static int number(Object value, String name) throws IOException {
        if (!(value instanceof Number number)) {
            throw new IOException("falta o es inválido el campo NBT " + name);
        }
        return number.intValue();
    }

    /** Sponge declara Width/Height/Length como unsigned short dentro de NBT. */
    private static int unsignedDimension(Object value, String name) throws IOException {
        if (value instanceof Short number) {
            return number & 0xffff;
        }
        return number(value, name);
    }

    private static int optionalNumber(Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static byte[] byteArray(Object value, String name) throws IOException {
        if (!(value instanceof byte[] bytes)) {
            throw new IOException("falta o es inválido el array NBT " + name);
        }
        return bytes;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> compound(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }

    private static int toLegacyId(String blockId) {
        String id = canonicalBlockId(blockId);
        int color = colorIndex(id);
        if (color >= 0) {
            if (id.endsWith("_wool")) return 35;
            if (id.endsWith("_stained_glass")) return 95;
            if (id.endsWith("_terracotta")) return 159;
            if (id.endsWith("_stained_glass_pane")) return 160;
            if (id.endsWith("_carpet")) return 171;
            if (id.endsWith("_concrete")) return 251;
            if (id.endsWith("_concrete_powder")) return 252;
            if (id.endsWith("_shulker_box")) return 219 + color;
        }
        if (id.equals("spruce_planks") || id.equals("birch_planks") || id.equals("jungle_planks")
                || id.equals("acacia_planks") || id.equals("dark_oak_planks")) return 5;
        if (id.equals("spruce_log") || id.equals("birch_log") || id.equals("jungle_log")) return 17;
        if (id.equals("acacia_log") || id.equals("dark_oak_log")) return 162;
        if (id.equals("spruce_leaves") || id.equals("birch_leaves") || id.equals("jungle_leaves")) return 18;
        if (id.equals("acacia_leaves") || id.equals("dark_oak_leaves")) return 161;
        if (id.equals("chiseled_sandstone") || id.equals("cut_sandstone")) return 24;
        if (id.equals("granite") || id.equals("polished_granite") || id.equals("diorite")
                || id.equals("polished_diorite") || id.equals("andesite") || id.equals("polished_andesite")) return 1;
        if (id.equals("coarse_dirt") || id.equals("podzol")) return 3;
        if (id.equals("chiseled_stone_bricks") || id.equals("mossy_stone_bricks")
                || id.equals("cracked_stone_bricks")) return 98;
        if (id.equals("chiseled_quartz_block") || id.equals("quartz_pillar")) return 155;
        return MODERN_TO_LEGACY.getOrDefault(id, -1);
    }

    private static int toLegacyData(String blockId) {
        String id = canonicalBlockId(blockId);
        int color = colorIndex(id);
        if (color >= 0 && (id.endsWith("_wool") || id.endsWith("_stained_glass")
                || id.endsWith("_terracotta") || id.endsWith("_stained_glass_pane")
                || id.endsWith("_carpet") || id.endsWith("_concrete")
                || id.endsWith("_concrete_powder") || id.endsWith("_shulker_box"))) {
            return color;
        }
        return switch (id) {
            case "spruce_planks", "spruce_log", "spruce_leaves" -> 1;
            case "birch_planks", "birch_log", "birch_leaves" -> 2;
            case "jungle_planks", "jungle_log", "jungle_leaves" -> 3;
            case "acacia_planks", "acacia_log", "acacia_leaves" -> 4;
            case "dark_oak_planks", "dark_oak_log", "dark_oak_leaves" -> 5;
            case "chiseled_sandstone", "chiseled_quartz_block", "coarse_dirt",
                    "mossy_stone_bricks" -> 1;
            case "cut_sandstone", "quartz_pillar", "podzol", "cracked_stone_bricks" -> 2;
            case "granite" -> 1;
            case "polished_granite" -> 2;
            case "diorite" -> 3;
            case "polished_diorite" -> 4;
            case "andesite" -> 5;
            case "polished_andesite", "chiseled_stone_bricks" -> 6;
            default -> 0;
        };
    }

    /** Bloque de un id numérico de Java pre-1.13 con su metadato, o null si no hay equivalente en PNX. */
    static Blk javaBlock(int id, int metadata) {
        return resolveJava(id, metadata);
    }

    /** Bloque de un id numérico de Java pre-1.13, o null si ningún candidato está registrado en PNX. */
    private static Blk resolveJava(int id, int metadata) {
        Blk direct = RegionEditor.resolveLegacy(id, metadata);
        if (direct != null) return direct;
        String exact = LegacyNames.javaLegacyState(id, metadata);
        if (exact != null) {
            Blk exactBlock = RegionEditor.resolve(normalizeBlockState(exact));
            if (exactBlock != null) return exactBlock;
        }
        String picked = LegacyNames.firstRegistered(LegacyNames.javaCandidates(id, metadata), LegacyNames.REGISTERED);
        return picked == null ? null : RegionEditor.resolve(picked);
    }

    /**
     * Bloque de una entrada de paleta Sponge. Primero el nombre tal cual; si no está en PNX, los nombres
     * de Bedrock o de Java 1.13-1.16 con sus estados (madera, color, variante).
     */
    private static Blk resolveSponge(String key) {
        // Orientación Java (escalera, puerta, cartel, pistón...): se traduce desde sus estados, porque el metadato
        // pre-1.13 de la tabla usa otra numeración para pistones, trampillas, botones y puertas.
        Blk oriented = RegionEditor.resolveOriented(key);
        if (oriented != null) {
            return oriented;
        }
        // Nombres modernos de Java (clay, andesite, spruce_planks...) que en Nukkit-MOT son variantes de un id legacy.
        int[] legacy = LegacyNames.legacyOfName(key);
        if (legacy != null) {
            Blk direct = RegionEditor.resolveLegacy(legacy[0], legacy[1]);
            if (direct != null) {
                return direct;
            }
        }
        String picked = LegacyNames.repairFor(normalizeBlockState(key), LegacyNames.stateMap(key));
        return picked == null ? null : RegionEditor.resolve(picked);
    }

    static String canonicalBlockId(String blockId) {
        String id = blockId.toLowerCase(Locale.ROOT);
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }

    private static int colorIndex(String id) {
        for (int i = 0; i < LEGACY_COLORS.length; i++) {
            if (id.startsWith(LEGACY_COLORS[i] + "_")) {
                return i;
            }
        }
        return -1;
    }

    private static Map<Integer, String> createLegacyMap() {
        Map<Integer, String> map = new LinkedHashMap<>();
        String[] entries = {
                "0=air", "1=stone", "2=grass_block", "3=dirt", "4=cobblestone", "5=oak_planks",
                "6=oak_sapling", "7=bedrock", "8=water", "9=water", "10=lava", "11=lava",
                "12=sand", "13=gravel", "14=gold_ore", "15=iron_ore", "16=coal_ore", "17=oak_log",
                "18=oak_leaves", "19=sponge", "20=glass", "21=lapis_ore", "22=lapis_block",
                "23=dispenser", "24=sandstone", "25=note_block", "26=red_bed", "27=powered_rail",
                "28=detector_rail", "29=sticky_piston", "30=cobweb", "31=short_grass", "32=dead_bush",
                "33=piston", "34=piston_head", "35=white_wool", "36=moving_piston", "37=dandelion",
                "38=poppy", "39=brown_mushroom", "40=red_mushroom", "41=gold_block", "42=iron_block",
                "43=stone_slab", "44=stone_slab", "45=bricks", "46=tnt", "47=bookshelf",
                "48=mossy_cobblestone", "49=obsidian", "50=torch", "51=fire", "52=spawner",
                "53=oak_stairs", "54=chest", "55=redstone_wire", "56=diamond_ore", "57=diamond_block",
                "58=crafting_table", "59=wheat", "60=farmland", "61=furnace", "62=furnace",
                "63=oak_sign", "64=oak_door", "65=ladder", "66=rail", "67=cobblestone_stairs",
                "68=oak_wall_sign", "69=lever", "70=stone_pressure_plate", "71=iron_door",
                "72=oak_pressure_plate", "73=redstone_ore", "74=redstone_ore", "75=redstone_torch",
                "76=redstone_torch", "77=stone_button", "78=snow", "79=ice", "80=snow_block",
                "81=cactus", "82=clay", "83=sugar_cane", "84=jukebox", "85=oak_fence",
                "86=pumpkin", "87=netherrack", "88=soul_sand", "89=glowstone", "90=nether_portal",
                "91=jack_o_lantern", "92=cake", "93=repeater", "94=repeater", "95=white_stained_glass",
                "96=oak_trapdoor", "97=infested_stone", "98=stone_bricks", "99=brown_mushroom_block",
                "100=red_mushroom_block", "101=iron_bars", "102=glass_pane", "103=melon",
                "104=pumpkin_stem", "105=melon_stem", "106=vine", "107=oak_fence_gate",
                "108=brick_stairs", "109=stone_brick_stairs", "110=mycelium", "111=lily_pad",
                "112=nether_bricks", "113=nether_brick_fence", "114=nether_brick_stairs",
                "115=nether_wart", "116=enchanting_table", "117=brewing_stand", "118=cauldron",
                "119=end_portal", "120=end_portal_frame", "121=end_stone", "122=dragon_egg",
                "123=redstone_lamp", "124=redstone_lamp", "125=oak_slab", "126=oak_slab",
                "127=cocoa", "128=sandstone_stairs", "129=emerald_ore", "130=ender_chest",
                "131=tripwire_hook", "132=tripwire", "133=emerald_block", "134=spruce_stairs",
                "135=birch_stairs", "136=jungle_stairs", "137=command_block", "138=beacon",
                "139=cobblestone_wall", "140=flower_pot", "141=carrots", "142=potatoes",
                "143=oak_button", "144=skeleton_skull", "145=anvil", "146=trapped_chest",
                "147=light_weighted_pressure_plate", "148=heavy_weighted_pressure_plate",
                "149=unpowered_comparator", "150=comparator", "151=daylight_detector",
                "152=redstone_block", "153=nether_quartz_ore", "154=hopper", "155=quartz_block",
                "156=quartz_stairs", "157=activator_rail", "158=dropper", "159=white_terracotta",
                "160=white_stained_glass_pane", "161=acacia_leaves", "162=acacia_log",
                "163=acacia_stairs", "164=dark_oak_stairs", "165=slime_block", "166=barrier",
                "167=iron_trapdoor", "168=prismarine", "169=sea_lantern", "170=hay_block",
                "171=white_carpet", "172=terracotta", "173=coal_block", "174=packed_ice",
                "175=sunflower", "178=daylight_detector", "179=red_sandstone", "180=red_sandstone_stairs",
                "181=red_sandstone", "182=red_sandstone_slab", "207=beetroots", "209=end_gateway",
                "204=purpur_block",
                "183=spruce_fence_gate", "184=birch_fence_gate", "185=jungle_fence_gate",
                "186=dark_oak_fence_gate", "187=acacia_fence_gate", "188=spruce_fence", "189=birch_fence",
                "190=jungle_fence", "191=dark_oak_fence", "192=acacia_fence", "193=spruce_door",
                "194=birch_door", "195=jungle_door", "196=acacia_door", "197=dark_oak_door", "198=end_rod",
                "199=chorus_plant", "200=chorus_flower", "201=purpur_block", "202=purpur_pillar",
                "203=purpur_stairs", "205=purpur_slab", "206=end_stone_bricks", "208=dirt_path",
                "210=command_block", "211=repeating_command_block", "212=chain_command_block",
                "213=magma_block", "214=nether_wart_block", "215=red_nether_bricks", "216=bone_block",
                "217=structure_void", "218=observer", "255=structure_block"
        };
        for (String entry : entries) {
            String[] pair = entry.split("=", 2);
            map.put(Integer.parseInt(pair[0]), pair[1].trim());
        }
        return Collections.unmodifiableMap(map);
    }

    private static Map<String, Integer> createReverseLegacyMap() {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> entry : LEGACY_TO_MODERN.entrySet()) {
            map.putIfAbsent(entry.getValue(), entry.getKey());
        }
        return Collections.unmodifiableMap(map);
    }
}
