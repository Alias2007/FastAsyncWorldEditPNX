package com.fastasyncworldedit.pnx;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Traducción de ids y nombres viejos a los ids modernos de PNX: ids numéricos de Java pre-1.13 (por id y
 * metadato) y nombres de Bedrock o de Java 1.13-1.16 (con sus estados). Lo usan los esquemas, //fixblock y
 * //worldfix al reparar bloques que PNX no reconoce.
 */
final class LegacyNames {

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
    /**
     * Nombre de Java (1.13+, sin estados) -> identificador de Bedrock que registra PNX. PNX registra los ids de
     * Bedrock (por ejemplo {@code noteblock}, {@code portal}, {@code stone_stairs}), así que los nombres de Java
     * se traducen con esta tabla. Vacía si el recurso no está.
     */
    static final Map<String, String> JAVA_TO_BEDROCK = loadJavaToBedrock();

    /** Mapa completo de estados Java legacy (id:metadato) a estados nombrados modernos. */
    private static final Map<Integer, String> JAVA_LEGACY_STATES = loadJavaLegacyStates();

    /** Una entrada de la tabla Java legacy: id, metadato y los estados de su nombre moderno. */
    private record LegacyEntry(int id, int meta, Map<String, String> states) {
    }

    /** Entradas de la tabla por nombre moderno sin prefijo ni estados, en el orden del archivo. */
    private static final Map<String, List<LegacyEntry>> LEGACY_BY_NAME = loadLegacyByName();

    private static Map<String, List<LegacyEntry>> loadLegacyByName() {
        Map<String, List<LegacyEntry>> byName = new HashMap<>();
        try (InputStream in = LegacyNames.class.getResourceAsStream("/java_legacy_blocks.txt")) {
            if (in == null) {
                return byName;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    String[] parts = line.trim().split("\\s+", 2);
                    if (parts.length != 2) {
                        continue;
                    }
                    String[] key = parts[0].split(":", 2);
                    if (key.length != 2) {
                        continue;
                    }
                    try {
                        int id = Integer.parseInt(key[0]);
                        int data = Integer.parseInt(key[1]);
                        if (id < 0 || id > 4095 || data < 0 || data > 15) {
                            continue;
                        }
                        String full = parts[1].toLowerCase(Locale.ROOT);
                        int open = full.indexOf('[');
                        String bare = open < 0 ? full : full.substring(0, open);
                        if (bare.startsWith("minecraft:")) {
                            bare = bare.substring("minecraft:".length());
                        }
                        byName.computeIfAbsent(bare, k -> new ArrayList<>())
                                .add(new LegacyEntry(id, data, stateMap(full)));
                    } catch (NumberFormatException ignored) {
                        // Una entrada dañada no debe bloquear el resto del mapa.
                    }
                }
            }
        } catch (IOException ignored) {
            byName.clear();
        }
        return byName;
    }

    /**
     * Id y metadato Java pre-1.13 de un nombre moderno de paleta, como {@code minecraft:spruce_slab[type=top]}.
     * Solo acepta una entrada cuyos estados estén todos en la paleta; así no se elige una orientación o tipo al azar.
     *
     * @return {id, metadato}, o null si la tabla no tiene una entrada que encaje
     */
    static int[] legacyOfName(String paletteName) {
        String full = paletteName.toLowerCase(Locale.ROOT).trim();
        int open = full.indexOf('[');
        String bare = open < 0 ? full : full.substring(0, open);
        if (bare.startsWith("minecraft:")) {
            bare = bare.substring("minecraft:".length());
        }
        // Nombres de versiones posteriores a 1.13 que pre-1.13 llamaba de otra forma.
        bare = NAME_ALIASES.getOrDefault(bare, bare);
        List<LegacyEntry> entries = LEGACY_BY_NAME.get(bare);
        Map<String, String> actual = stateMap(full);
        if (entries == null) {
            // Bloques de versiones nuevas sin id pre-1.13: aproximación por forma y color.
            int[] approx = APPROX_BY_NAME.get(bare);
            if (approx == null) {
                return null;
            }
            // Las losas de la mitad superior usan el bit 0x08 también en pre-1.13.
            boolean top = bare.endsWith("_slab") && "top".equals(actual.get("type"));
            return new int[] {approx[0], approx[1] | (top ? 8 : 0)};
        }
        for (LegacyEntry entry : entries) {
            if (statesMatch(entry.states(), actual, Set.of())) {
                return new int[] {entry.id(), entry.meta()};
            }
        }
        // Pre-1.13 la bisagra de una puerta solo se guarda en la mitad superior: si no hay coincidencia exacta,
        // se acepta cualquier bisagra.
        for (LegacyEntry entry : entries) {
            if (statesMatch(entry.states(), actual, Set.of("hinge"))) {
                return new int[] {entry.id(), entry.meta()};
            }
        }
        // La tabla no lista esta combinación (por ejemplo, powered=true en una puerta): se ignoran los estados que
        // pre-1.13 no guardaba, pero se conservan la mitad y la orientación.
        // Puertas: la mitad superior no guarda la orientación ni la bisagra en pre-1.13. El resto conserva facing.
        Set<String> relaxed = bare.endsWith("_door")
                ? Set.of("hinge", "powered", "open", "facing")
                : Set.of("hinge", "powered", "open");
        for (LegacyEntry entry : entries) {
            if (statesMatch(entry.states(), actual, relaxed)) {
                return new int[] {entry.id(), entry.meta()};
            }
        }
        // Estados de forma que pre-1.13 no distinguía (escalera curva, cama ocupada): se conserva la orientación.
        for (LegacyEntry entry : entries) {
            if (statesMatch(entry.states(), actual, Set.of("shape", "occupied", "part", "powered", "open", "hinge"))) {
                return new int[] {entry.id(), entry.meta()};
            }
        }
        // Último recurso: la primera entrada del mismo nombre, para conservar al menos la forma general.
        LegacyEntry first = entries.get(0);
        return new int[] {first.id(), first.meta()};
    }

    /** Aproximaciones {id, metadato} por nombre moderno, de java_modern_approx.txt. */
    private static final Map<String, int[]> APPROX_BY_NAME = loadApproximations();

    private static Map<String, int[]> loadApproximations() {
        Map<String, int[]> approx = new HashMap<>();
        try (InputStream in = LegacyNames.class.getResourceAsStream("/java_modern_approx.txt")) {
            if (in == null) {
                return approx;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length != 2) {
                        continue;
                    }
                    String[] key = parts[1].split(":", 2);
                    if (key.length != 2) {
                        continue;
                    }
                    try {
                        int id = Integer.parseInt(key[0]);
                        int data = Integer.parseInt(key[1]);
                        if (id >= 0 && id <= 4095 && data >= 0 && data <= 15) {
                            approx.putIfAbsent(parts[0].toLowerCase(Locale.ROOT), new int[] {id, data});
                        }
                    } catch (NumberFormatException ignored) {
                        // Una línea dañada no debe bloquear el resto.
                    }
                }
            }
        } catch (IOException ignored) {
            approx.clear();
        }
        return approx;
    }

    /** Nombres modernos que equivalen a otro nombre de la tabla pre-1.13. */
    private static final Map<String, String> NAME_ALIASES = Map.of(
            "smooth_stone_slab", "stone_slab",
            "smooth_quartz_slab", "quartz_slab",
            "short_grass", "grass",
            "water_cauldron", "cauldron");

    private static boolean statesMatch(Map<String, String> wanted, Map<String, String> actual, Set<String> ignored) {
        for (Map.Entry<String, String> state : wanted.entrySet()) {
            if (ignored.contains(state.getKey())) {
                continue;
            }
            if (!state.getValue().equalsIgnoreCase(actual.get(state.getKey()))) {
                return false;
            }
        }
        return true;
    }

    /** Obtiene la conversión exacta de un ID/metadato Java anterior a 1.13. */
    static String javaLegacyState(int id, int metadata) {
        if (id < 0 || id > 4095) {
            return null;
        }
        return JAVA_LEGACY_STATES.get((id << 4) | (metadata & 0x0f));
    }

    private static Map<Integer, String> loadJavaLegacyStates() {
        Map<Integer, String> table = new HashMap<>();
        try (InputStream in = LegacyNames.class.getResourceAsStream("/java_legacy_blocks.txt")) {
            if (in == null) {
                return table;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    String[] parts = line.trim().split("\\s+", 2);
                    if (parts.length != 2) {
                        continue;
                    }
                    String[] key = parts[0].split(":", 2);
                    if (key.length != 2) {
                        continue;
                    }
                    try {
                        int id = Integer.parseInt(key[0]);
                        int data = Integer.parseInt(key[1]);
                        if (id >= 0 && id <= 4095 && data >= 0 && data <= 15) {
                            table.put((id << 4) | data, parts[1]);
                        }
                    } catch (NumberFormatException ignored) {
                        // Una entrada dañada no debe bloquear el resto del mapa.
                    }
                }
            }
        } catch (IOException ignored) {
            table.clear();
        }
        return Map.copyOf(table);
    }

    /** Comprueba si un id está registrado en PNX; se usa al elegir entre candidatos. */
    static final Predicate<String> REGISTERED = id -> RegionEditor.canonicalId(id) != null;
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
                if (id >= 235 && id <= 250) {
                    // Terracota esmaltada: id 235 blanca ... 250 negra; el metadato es la orientación.
                    names.add(Schematics.LEGACY_COLORS[id - 235] + "_glazed_terracotta");
                } else if (id >= 219 && id <= 234) {
                    // Las cajas de shulker tienen un id por color (219 blanco ... 234 negro); el metadato no se usa.
                    names.add(Schematics.LEGACY_COLORS[id - 219] + "_shulker_box");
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
                        names.add(Schematics.LEGACY_COLORS[variant] + suffix);
                    }
                }
            }
        }
        String base = Schematics.LEGACY_TO_MODERN.get(id);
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
        String name = Schematics.canonicalBlockId(rawName);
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

    /**
     * Primer candidato con id registrado en PNX, con prefijo minecraft:, o null si ninguno. Un candidato sin
     * registro se prueba también con su traducción de Java a Bedrock.
     */
    static String firstRegistered(List<String> candidates, Predicate<String> registered) {
        for (String candidate : candidates) {
            String id = candidate.contains(":") ? candidate : "minecraft:" + candidate;
            if (registered.test(id)) {
                return id;
            }
            String bedrock = JAVA_TO_BEDROCK.get(id);
            if (bedrock != null && registered.test(bedrock)) {
                return bedrock;
            }
        }
        return null;
    }

    /**
     * Id registrado con el que se repara un bloque, a partir de su nombre y estados: primero el nombre tal cual,
     * luego sus equivalentes de Bedrock o Java. Null si ninguno existe en PNX.
     */
    static String repairFor(String name, Map<String, String> states) {
        List<String> candidates = new ArrayList<>();
        candidates.add(name);
        candidates.addAll(bedrockCandidates(name, states));
        return firstRegistered(candidates, REGISTERED);
    }

    private static Map<String, String> loadJavaToBedrock() {
        Map<String, String> table = new HashMap<>();
        try (InputStream in = LegacyNames.class.getResourceAsStream("/java_block_names.txt")) {
            if (in == null) {
                return table;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length == 2) {
                        table.put(parts[0], parts[1]);
                    }
                }
            }
        } catch (IOException e) {
            table.clear();
        }
        return table;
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

    static String value(Map<String, String> states, String key) {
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
        for (String color : Schematics.LEGACY_COLORS) {
            if (color.equals(value)) {
                return value;
            }
        }
        return "white";
    }
}
