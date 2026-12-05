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
                    Block block = clip.blocks()[(x * clip.sizeY() + y) * clip.sizeZ() + z];
                    int legacyId = block == null ? 0 : toLegacyId(block.getId());
                    if (block != null && legacyId < 0) {
                        legacyId = 1;
                        replaced++;
                    }
                    blocks[index++] = (byte) (legacyId & 0xff);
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
        byte[] addBlocks = root.get("AddBlocks") instanceof byte[] bytes ? bytes : null;
        int offX = optionalNumber(root.get("WEOffsetX"), 0);
        int offY = optionalNumber(root.get("WEOffsetY"), 0);
        int offZ = optionalNumber(root.get("WEOffsetZ"), 0);

        Block[] blocks = new Block[(int) volume];
        List<String> unknown = new ArrayList<>();
        long repaired = 0;
        int index = 0;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int id = source[index] & 0xff;
                    if (addBlocks != null && (index >> 1) < addBlocks.length) {
                        int packed = addBlocks[index >> 1] & 0xff;
                        int high = (index & 1) == 0 ? packed & 0x0f : (packed >>> 4) & 0x0f;
                        id |= high << 8;
                    }
                    String modernId = LEGACY_TO_MODERN.get(id);
                    Block resolved = modernId == null ? null : RegionEditor.resolve(modernId);
                    if (resolved == null) {
                        String unknownId = "legacy:" + id;
                        if (!unknown.contains(unknownId)) {
                            unknown.add(unknownId);
                        }
                        resolved = fallback;
                        repaired++;
                    }
                    blocks[(x * sy + y) * sz + z] = resolved == null ? null : resolved.clone();
                    index++;
                }
            }
        }
        return new LoadResult(new Clipboard.Clip(sx, sy, sz, offX, offY, offZ, blocks),
                repaired, List.copyOf(unknown), "MCEdit .schematic");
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
        for (Map.Entry<String, Object> entry : palette.entrySet()) {
            int paletteIndex = number(entry.getValue(), "índice de Palette");
            if (ids[paletteIndex] != null) {
                throw new IOException("índice de Palette duplicado: " + paletteIndex);
            }
            ids[paletteIndex] = normalizeBlockState(entry.getKey());
        }

        int[] offset = readOffset(root);
        Block[] blocks = new Block[(int) volume];
        List<String> unknown = new ArrayList<>();
        long repaired = 0;
        int[] cursor = {0};

        // Sponge almacena los bloques con X rápido, luego Z y finalmente Y.
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int paletteIndex = readVarInt(encoded, cursor);
                    if (paletteIndex < 0 || paletteIndex >= ids.length || ids[paletteIndex] == null) {
                        throw new IOException("BlockData contiene un índice de paleta inválido: " + paletteIndex);
                    }
                    String id = ids[paletteIndex];
                    Block resolved = RegionEditor.resolve(id);
                    if (resolved == null) {
                        if (!unknown.contains(id)) {
                            unknown.add(id);
                        }
                        resolved = fallback;
                        repaired++;
                    }
                    blocks[(x * sy + y) * sz + z] = resolved == null ? null : resolved.clone();
                }
            }
        }
        if (cursor[0] != encoded.length) {
            throw new IOException("BlockData tiene bytes sobrantes o datos mal formados");
        }
        return new LoadResult(new Clipboard.Clip(sx, sy, sz, offset[0], offset[1], offset[2], blocks),
                repaired, List.copyOf(unknown), "Sponge .schem");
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
        if (volume > RegionEditor.MAX_VOLUME) {
            throw new IOException("el esquema tiene " + volume + " bloques; el máximo es " + RegionEditor.MAX_VOLUME);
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
        String canonical = blockId.toLowerCase(Locale.ROOT);
        if (canonical.startsWith("minecraft:")) {
            canonical = canonical.substring("minecraft:".length());
        }
        return MODERN_TO_LEGACY.getOrDefault(canonical, -1);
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
