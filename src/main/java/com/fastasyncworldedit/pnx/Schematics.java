package com.fastasyncworldedit.pnx;

import org.powernukkitx.block.Block;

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
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Lectura y escritura de esquemas NBT:
 * - .schematic: formato clásico MCEdit/WorldEdit (Alpha).
 * - .schem: formato Sponge v2/v3.
 *
 * El portapapeles de este plugin solo representa identificadores de bloque. Por eso se conservan
 * dimensiones, posición y tipo de bloque, pero no los estados ni los metadatos de orientación.
 */
public final class Schematics {

    public static final String EXTENSION = ".schematic";
    public static final String SPONGE_EXTENSION = ".schem";

    private static final String FOLDER = "schematic";
    private static final int MAX_PALETTE = 65_536;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final String[] LEGACY_COLORS = {
            "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
    };
    private static final String[] WOODS = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak"};
    private static final String[] SLABS = {"stone_slab", "sandstone_slab", "oak_slab", "cobblestone_slab",
            "brick_slab", "stone_brick_slab", "nether_brick_slab", "quartz_slab"};
    private static final String[] DOUBLE_SLABS = {"smooth_stone", "smooth_sandstone", "oak_planks",
            "cobblestone", "bricks", "stone_bricks", "nether_bricks", "quartz_block"};
    private static final String[] FLOWERS = {"poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip",
            "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy"};
    private static final String[] DOUBLE_PLANTS = {"sunflower", "lilac", "tall_grass", "large_fern",
            "rose_bush", "peony"};
    private static final String[] INFESTED = {"infested_stone", "infested_cobblestone", "infested_stone_bricks",
            "infested_mossy_stone_bricks", "infested_cracked_stone_bricks", "infested_chiseled_stone_bricks"};
    /** Comprueba si un id está registrado en PNX; se usa al elegir entre candidatos. */
    private static final Predicate<String> REGISTERED = id -> RegionEditor.canonicalId(id) != null;
    private static final Map<Integer, String> LEGACY_TO_MODERN = createLegacyMap();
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
                            || n.toLowerCase(Locale.ROOT).endsWith(SPONGE_EXTENSION))
                    .forEach(names::add);
        }
        return new ArrayList<>(names);
    }

    /** Guarda un .schematic clásico MCEdit/WorldEdit. Los bloques sin ID clásico se sustituyen por piedra. */
    public static SaveResult save(Path file, Clipboard.Clip clip) throws IOException {
        validateDimensions(clip.sizeX(), clip.sizeY(), clip.sizeZ(), true);
        byte[] blocks = new byte[(int) clip.volume()];
        byte[] data = new byte[blocks.length];
        long replaced = 0;

        // El orden clásico de MCEdit es X rápido, luego Z y finalmente Y.
        int index = 0;
        for (int y = 0; y < clip.sizeY(); y++) {
            for (int z = 0; z < clip.sizeZ(); z++) {
                for (int x = 0; x < clip.sizeX(); x++) {
                    Block block = clip.blockAt((x * clip.sizeY() + y) * clip.sizeZ() + z);
                    int legacyId = block == null ? 0 : toLegacyId(block.getId());
                    int legacyData = block == null ? 0 : toLegacyData(block.getId());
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

    /**
     * Carga el formato por su estructura NBT, no solo por la extensión.
     * Acepta MCEdit .schematic y Sponge .schem v2/v3 (comprimidos o NBT sin comprimir).
     */
    public static LoadResult load(Path file, Block fallback) throws IOException {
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

    private static LoadResult loadMcEdit(Map<String, Object> root, Block fallback) throws IOException {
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
        List<Block> palette = new ArrayList<>();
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
                        Block resolved = resolveJava(id, metadata);
                        if (resolved == null) {
                            String unknownId = "legacy:" + id + ":" + metadata;
                            if (!unknown.contains(unknownId)) {
                                unknown.add(unknownId);
                            }
                            resolved = fallback;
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
                palette.toArray(new Block[0]), cells),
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
            byte[] encoded, Block fallback) throws IOException {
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
        List<Block> clipPalette = new ArrayList<>();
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
                        Block resolved = resolveSponge(keys[paletteIndex]);
                        if (resolved == null) {
                            if (!unknown.contains(id)) {
                                unknown.add(id);
                            }
                            resolved = fallback;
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
                clipPalette.toArray(new Block[0]), cells), repaired, List.copyOf(unknown), "Sponge .schem");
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

    /** Bloque de un id numérico de Java pre-1.13, o null si ningún candidato está registrado en PNX. */
    private static Block resolveJava(int id, int metadata) {
        String picked = firstRegistered(javaCandidates(id, metadata), REGISTERED);
        return picked == null ? null : RegionEditor.resolve(picked);
    }

    /**
     * Bloque de una entrada de paleta Sponge. Primero el nombre tal cual; si no está en PNX, los nombres
     * de Bedrock o de Java 1.13-1.16 con sus estados (madera, color, variante).
     */
    private static Block resolveSponge(String key) {
        String name = normalizeBlockState(key);
        Block exact = RegionEditor.resolve(name);
        if (exact != null) {
            return exact;
        }
        String picked = firstRegistered(bedrockCandidates(name, stateMap(key)), REGISTERED);
        return picked == null ? null : RegionEditor.resolve(picked);
    }

    /**
     * Nombres modernos candidatos para un id numérico de Java pre-1.13 y su metadato, del más específico al
     * más general. El último es el bloque base del id, para que una variante desconocida no pierda todo el bloque.
     */
    static List<String> javaCandidates(int id, int data) {
        int variant = data & 0x0f;
        List<String> names = new ArrayList<>(3);
        switch (id) {
            case 1 -> names.add(switch (variant) {
                case 1 -> "granite";
                case 2 -> "polished_granite";
                case 3 -> "diorite";
                case 4 -> "polished_diorite";
                case 5 -> "andesite";
                case 6 -> "polished_andesite";
                default -> "stone";
            });
            case 2 -> names.add("grass_block");
            case 3 -> names.add(switch (variant) {
                case 1 -> "coarse_dirt";
                case 2 -> "podzol";
                default -> "dirt";
            });
            // Un metadato fuera de rango no adivina una variante: se usa el bloque base del id.
            case 5 -> {
                if (variant < WOODS.length) names.add(WOODS[variant] + "_planks");
            }
            case 6 -> {
                if ((data & 7) < WOODS.length) names.add(WOODS[data & 7] + "_sapling");
            }
            case 12 -> names.add(variant == 1 ? "red_sand" : "sand");
            case 17 -> names.add(WOODS[variant & 3] + "_log");
            case 18 -> names.add(WOODS[variant & 3] + "_leaves");
            case 19 -> names.add(variant == 1 ? "wet_sponge" : "sponge");
            case 24 -> names.add(switch (variant) {
                case 1 -> "chiseled_sandstone";
                case 2 -> "cut_sandstone";
                default -> "sandstone";
            });
            case 31 -> {
                // 0 = arbusto muerto, 1 = hierba, 2 = helecho (en Java 1.13+ la hierba se llama short_grass)
                if (variant == 0) names.add("dead_bush");
                else if (variant == 2) names.add("fern");
                else {
                    names.add("short_grass");
                    names.add("grass");
                }
            }
            case 32 -> names.add("dead_bush");
            case 37 -> names.add("dandelion");
            case 38 -> {
                if (variant < FLOWERS.length) names.add(FLOWERS[variant]);
            }
            case 43 -> names.add(DOUBLE_SLABS[variant & 7]);
            case 44 -> names.add(SLABS[variant & 7]);
            case 97 -> {
                if (variant < INFESTED.length) names.add(INFESTED[variant]);
            }
            case 125 -> {
                if ((data & 7) < WOODS.length) names.add(WOODS[data & 7] + "_planks");
            }
            case 126 -> {
                if ((data & 7) < WOODS.length) names.add(WOODS[data & 7] + "_slab");
            }
            case 139 -> names.add(variant == 1 ? "mossy_cobblestone_wall" : "cobblestone_wall");
            case 161 -> names.add(variant == 1 ? "dark_oak_leaves" : "acacia_leaves");
            case 162 -> names.add(variant == 1 ? "dark_oak_log" : "acacia_log");
            case 175 -> {
                if (variant < DOUBLE_PLANTS.length) names.add(DOUBLE_PLANTS[variant]);
            }
            case 98 -> names.add(switch (variant) {
                case 1 -> "mossy_stone_bricks";
                case 2 -> "cracked_stone_bricks";
                case 3 -> "chiseled_stone_bricks";
                default -> "stone_bricks";
            });
            case 155 -> names.add(switch (variant) {
                case 1 -> "chiseled_quartz_block";
                case 2 -> "quartz_pillar";
                default -> "quartz_block";
            });
            default -> {
                // Colores: lana, cristal, terracota, panel de cristal, alfombra, concreto y cajas de shulker.
                if (id >= 219 && id <= 234) {
                    // Las cajas de shulker tienen un id por color (219 blanco ... 234 negro); el metadato no se usa.
                    names.add(LEGACY_COLORS[id - 219] + "_shulker_box");
                } else {
                    String suffix = switch (id) {
                        case 35 -> "_wool";
                        case 95 -> "_stained_glass";
                        case 159 -> "_terracotta";
                        case 160 -> "_stained_glass_pane";
                        case 171 -> "_carpet";
                        case 251 -> "_concrete";
                        case 252 -> "_concrete_powder";
                        default -> null;
                    };
                    if (suffix != null) {
                        names.add(LEGACY_COLORS[variant] + suffix);
                    }
                }
            }
        }
        String base = LEGACY_TO_MODERN.get(id);
        if (base != null && !names.contains(base)) {
            names.add(base);
        }
        return names;
    }

    /**
     * Nombres candidatos para un nombre de Bedrock pre-1.13 (o de Java 1.13-1.16) con sus estados.
     * No incluye el nombre tal cual: {@link #resolveSponge} lo prueba antes.
     */
    static List<String> bedrockCandidates(String rawName, Map<String, String> states) {
        String name = canonicalBlockId(rawName);
        String wood = woodOf(states, name.equals("log2") || name.equals("leaves2") ? "acacia" : "oak");
        String color = colorOf(states);
        String type;
        return switch (name) {
            case "grass" -> List.of("grass_block");
            case "grass_path" -> List.of("dirt_path");
            case "dirt" -> {
                type = value(states, "dirt_type");
                yield List.of(type.equals("coarse") ? "coarse_dirt" : type.equals("podzol") ? "podzol" : "dirt");
            }
            case "stone" -> {
                type = value(states, "stone_type");
                yield List.of(switch (type) {
                    case "granite" -> "granite";
                    case "polished_granite" -> "polished_granite";
                    case "diorite" -> "diorite";
                    case "polished_diorite" -> "polished_diorite";
                    case "andesite" -> "andesite";
                    case "polished_andesite" -> "polished_andesite";
                    default -> "stone";
                });
            }
            case "sandstone", "red_sandstone" -> {
                type = value(states, "sand_stone_type");
                String prefix = name.equals("red_sandstone") ? "red_" : "";
                String base = prefix + "sandstone";
                yield List.of(switch (type) {
                    case "smooth" -> "smooth_" + base;
                    case "cut" -> "cut_" + base;
                    case "heiroglyphs" -> "chiseled_" + base;
                    default -> base;
                });
            }
            case "stonebrick" -> {
                type = value(states, "stone_brick_type");
                yield List.of(switch (type) {
                    case "mossy_stone_brick" -> "mossy_stone_bricks";
                    case "cracked_stone_brick" -> "cracked_stone_bricks";
                    case "chiseled_stone_brick" -> "chiseled_stone_bricks";
                    default -> "stone_bricks";
                });
            }
            case "stone_slab" -> {
                type = value(states, "stone_slab_type");
                yield List.of(switch (type) {
                    case "sand", "sandstone" -> "sandstone_slab";
                    case "wood" -> "oak_slab";
                    case "cobblestone" -> "cobblestone_slab";
                    case "brick" -> "brick_slab";
                    case "stone_brick" -> "stone_brick_slab";
                    case "nether_brick" -> "nether_brick_slab";
                    case "quartz" -> "quartz_slab";
                    default -> "stone_slab";
                });
            }
            case "planks" -> List.of(wood + "_planks");
            case "log", "log2" -> List.of(wood + "_log");
            case "leaves", "leaves2" -> List.of(wood + "_leaves");
            case "sapling" -> List.of(wood + "_sapling");
            case "wooden_slab" -> List.of(wood + "_slab");
            case "wooden_stairs" -> List.of(wood + "_stairs");
            case "fence" -> List.of(wood + "_fence");
            case "fence_gate" -> List.of(wood + "_fence_gate");
            case "wooden_door" -> List.of(wood + "_door");
            case "trapdoor" -> List.of(wood + "_trapdoor");
            case "wooden_pressure_plate" -> List.of(wood + "_pressure_plate");
            case "wooden_button" -> List.of(wood + "_button");
            case "tallgrass" -> {
                type = value(states, "tall_grass_type");
                yield switch (type) {
                    case "tall" -> List.of("tall_grass");
                    case "fern" -> List.of("fern");
                    case "dead_bush" -> List.of("dead_bush");
                    default -> List.of("short_grass", "grass");
                };
            }
            case "double_plant" -> {
                type = value(states, "double_plant_type");
                yield List.of(switch (type) {
                    case "sunflower" -> "sunflower";
                    case "syringa" -> "lilac";
                    case "double_fern" -> "large_fern";
                    case "double_rose" -> "rose_bush";
                    case "paeonia" -> "peony";
                    default -> "tall_grass";
                });
            }
            case "red_flower" -> {
                type = value(states, "flower_type");
                yield List.of(switch (type) {
                    case "blue_orchid" -> "blue_orchid";
                    case "allium" -> "allium";
                    case "houstonia" -> "azure_bluet";
                    case "red_tulip" -> "red_tulip";
                    case "orange_tulip" -> "orange_tulip";
                    case "white_tulip" -> "white_tulip";
                    case "pink_tulip" -> "pink_tulip";
                    case "oxeye_daisy" -> "oxeye_daisy";
                    default -> "poppy";
                });
            }
            case "yellow_flower" -> List.of("dandelion");
            case "wool" -> List.of(color + "_wool");
            case "stained_hardened_clay" -> List.of(color + "_terracotta");
            case "hardened_clay" -> List.of("terracotta");
            case "stained_glass" -> List.of(color + "_stained_glass");
            case "stained_glass_pane" -> List.of(color + "_stained_glass_pane");
            case "carpet" -> List.of(color + "_carpet");
            case "concrete" -> List.of(color + "_concrete");
            case "concretepowder" -> List.of(color + "_concrete_powder");
            case "bed" -> List.of(color + "_bed");
            case "brick_block" -> List.of("bricks");
            case "nether_brick" -> List.of("nether_bricks");
            case "red_nether_brick" -> List.of("red_nether_bricks");
            case "end_bricks" -> List.of("end_stone_bricks");
            case "flowing_water" -> List.of("water");
            case "flowing_lava" -> List.of("lava");
            case "lit_redstone_ore" -> List.of("redstone_ore");
            case "unlit_redstone_torch", "lit_redstone_torch" -> List.of("redstone_torch");
            case "lit_pumpkin" -> List.of("jack_o_lantern");
            case "lit_furnace" -> List.of("furnace");
            case "snow_layer" -> List.of("snow");
            case "portal" -> List.of("nether_portal");
            case "mob_spawner" -> List.of("spawner");
            case "noteblock" -> List.of("note_block");
            case "melon_block" -> List.of("melon");
            default -> List.of();
        };
    }

    /** Primer candidato que {@code registered} acepta, con prefijo minecraft:, o null si ninguno. */
    static String firstRegistered(List<String> candidates, Predicate<String> registered) {
        for (String candidate : candidates) {
            String id = candidate.contains(":") ? candidate : "minecraft:" + candidate;
            if (registered.test(id)) {
                return id;
            }
        }
        return null;
    }

    /** Estados de una entrada de paleta: {@code minecraft:log[axis=y,wood_type=oak]} da {axis=y, wood_type=oak}. */
    static Map<String, String> stateMap(String paletteName) {
        int open = paletteName.indexOf('[');
        if (open < 0 || !paletteName.endsWith("]")) {
            return Map.of();
        }
        Map<String, String> states = new LinkedHashMap<>();
        for (String pair : paletteName.substring(open + 1, paletteName.length() - 1).split(",")) {
            int equals = pair.indexOf('=');
            if (equals > 0) {
                states.put(pair.substring(0, equals).trim(), pair.substring(equals + 1).trim());
            }
        }
        return states;
    }

    private static String value(Map<String, String> states, String key) {
        String value = states.get(key);
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static String woodOf(Map<String, String> states, String fallback) {
        String value = value(states, "wood_type");
        for (String wood : WOODS) {
            if (wood.equals(value)) {
                return wood;
            }
        }
        return fallback;
    }

    private static String colorOf(Map<String, String> states) {
        String value = value(states, "color");
        if (value.equals("silver")) {
            return "light_gray";
        }
        for (String color : LEGACY_COLORS) {
            if (color.equals(value)) {
                return value;
            }
        }
        return "white";
    }

    private static String canonicalBlockId(String blockId) {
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
                "175=sunflower"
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
