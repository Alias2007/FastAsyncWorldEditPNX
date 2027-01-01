package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockID;
import cn.nukkit.block.BlockUnknown;
import com.fastasyncworldedit.pnx.platform.Blk;
import com.fastasyncworldedit.pnx.platform.Blocks;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Adaptador del registro real de bloques de Nukkit-MOT.
 *
 * BlockID solo contiene nombres/alias legacy y no es una lista completa de los bloques
 * disponibles. La fuente de verdad es Block.list, inicializada por el propio servidor.
 */
final class NukkitMotBlocks implements Blocks {
    private static final Map<String, Integer> IDS = new HashMap<>();
    private static final Map<Integer, String> NAMES = new HashMap<>();
    /** Nombre de cada variante (id y metadato) de Nukkit-MOT, empaquetado como id * 16 + metadato. */
    private static final Map<String, Integer> VARIANTS = new HashMap<>();

    static {
        refreshRegistry();
    }

    NukkitMotBlocks() {
        // El servidor inicializa Block.list antes de habilitar los plugins. Repetir el
        // descubrimiento aquí también cubre registros inicializados durante el arranque.
        refreshRegistry();
    }

    /**
     * Reconstruye los nombres a partir del registro de Nukkit-MOT completo, sin el límite
     * artificial de 512 IDs. Block.list contiene una entrada por cada ID registrado.
     */
    private static synchronized void refreshRegistry() {
        IDS.clear();
        NAMES.clear();

        // Primero cargamos los alias legacy para que sigan funcionando comandos como
        // "grass", "planks" o "wood_stairs".
        for (Field field : BlockID.class.getFields()) {
            try {
                if (Modifier.isStatic(field.getModifiers()) && field.getType() == int.class) {
                    int id = field.getInt(null);
                    String key = normalize(field.getName());
                    IDS.putIfAbsent(key, id);
                    NAMES.putIfAbsent(id, key);
                }
            } catch (ReflectiveOperationException ignored) {
                // Un alias no accesible no debe impedir registrar los demás bloques.
            }
        }

        // Block.list es el registro que Nukkit-MOT construye desde sus clases Block.
        // Iteramos toda su longitud: los IDs modernos superan ampliamente 511.
        Class<?>[] registered = Block.list;
        if (registered == null) {
            return;
        }

        for (int id = 0; id < registered.length; id++) {
            if (registered[id] == null) {
                continue;
            }
            try {
                Block block = Block.get(id);
                if (block == null || block instanceof cn.nukkit.block.BlockUnknown) {
                    continue;
                }
                String key = normalize(block.getName());
                if (key.isEmpty() || key.equals("unknown")) {
                    continue;
                }
                IDS.putIfAbsent(key, id);
                // El nombre real del bloque tiene prioridad sobre un alias legacy.
                NAMES.put(id, key);
            } catch (RuntimeException ignored) {
                // Un bloque defectuoso aislado no debe excluir el resto del registro.
            }
        }

        // Block.get(id) solo devuelve el metadato 0. Las variantes (andesite, diorite, mossy_stone_bricks...)
        // se indexan aparte con su id y metadato reales. Los ids legacy van hasta 255.
        VARIANTS.clear();
        for (int id = 0; id < Math.min(registered.length, 256); id++) {
            if (registered[id] == null) {
                continue;
            }
            for (int meta = 0; meta < 16; meta++) {
                try {
                    Block block = Block.get(id, meta);
                    if (block == null || block instanceof cn.nukkit.block.BlockUnknown || block.getId() != id) {
                        continue;
                    }
                    String key = normalize(block.getName());
                    if (!key.isEmpty() && !key.equals("unknown")) {
                        VARIANTS.putIfAbsent(key, id * 16 + meta);
                    }
                } catch (RuntimeException ignored) {
                    // Una variante defectuosa no debe impedir las demás.
                }
            }
        }
    }

    static String normalize(String name) {
        if (name == null) {
            return "";
        }
        // Los ids numéricos conservan el signo: "-5" es un id legacy, no el texto "_5".
        if (name.trim().matches("-?\\d+")) {
            return name.trim();
        }
        String s = name.toLowerCase(Locale.ROOT).trim().replace("minecraft:", "")
                .replace(' ', '_').replace('-', '_');
        // Java separa las antorchas de pared en otro nombre; Nukkit usa el mismo nombre con otro metadato.
        s = s.replace("wall_torch", "torch");
        return s.startsWith("block_") ? s.substring(6) : s;
    }

    /** Nombres de Nukkit-MOT que corresponden a un nombre Java (puertas, carteles, trampillas, estandartes). */
    static List<String> nukkitCandidates(String key) {
        List<String> out = new ArrayList<>();
        if (key.equals("oak_door")) {
            out.add("wooden_door_block");
            out.add("wood_door_block");
        }
        if (key.endsWith("_door")) {
            out.add(key + "_block");
        }
        if (key.equals("oak_sign")) {
            out.add("sign_post");
        }
        if (key.endsWith("_wall_sign")) {
            out.add(key.replace("dark_oak", "darkoak"));
        } else if (key.endsWith("_sign")) {
            String base = key.substring(0, key.length() - "_sign".length());
            out.add(base + "_standing_sign");
            out.add(base.replace("dark_oak", "darkoak") + "_standing_sign");
        }
        if (key.equals("oak_wall_sign")) {
            out.add("wall_sign");
        }
        if (key.equals("oak_trapdoor")) {
            out.add("trapdoor");
        }
        if (key.endsWith("_banner")) {
            out.add("banner");
            out.add("standing_banner");
        }
        if (key.startsWith("dark_oak")) {
            out.add(key.replace("dark_oak", "darkoak"));
        }
        if (key.endsWith("_log")) {
            out.add(key.substring(0, key.length() - "_log".length()) + "_wood");
        }
        if (key.equals("hay_block")) {
            out.add("hay_bale");
        }
        if (key.equals("water_cauldron") || key.equals("powder_snow_cauldron")) {
            out.add("cauldron");
        }
        if (key.equals("nether_portal")) {
            out.add("nether_portal_block");
        }
        if (key.equals("purpur_pillar")) {
            out.add("purpur_block");
        }
        if (key.equals("jack_o_lantern")) {
            out.add("jack_o'lantern");
        }
        if (key.equals("repeater")) {
            out.add("unpowered_repeater");
        }
        if (key.equals("comparator")) {
            out.add("unpowered_comparator");
        }
        if (key.equals("cocoa")) {
            out.add("cocoa_beans");
        }
        if (key.equals("chipped_anvil")) {
            out.add("slighty_damaged_anvil");
        }
        if (key.equals("damaged_anvil")) {
            out.add("very_damaged_anvil");
        }
        return out;
    }

    /** Nombre de registro (id o variante) para un nombre Java; el mismo nombre si no hay alias. */
    private static String aliasKey(String key) {
        for (String alias : nukkitCandidates(key)) {
            if (IDS.containsKey(alias) || VARIANTS.containsKey(alias)) {
                return alias;
            }
        }
        return key;
    }

    /** Id de Nukkit-MOT para un nombre Java que el registro no tiene tal cual; null si no hay equivalente. */
    private static Integer aliasId(String key) {
        for (String alias : nukkitCandidates(key)) {
            Integer id = IDS.get(alias);
            if (id != null) {
                return id;
            }
        }
        return null;
    }

    /** Nombre Java equivalente a un nombre de registro de Nukkit-MOT, para leer sus estados. */
    private static String orientationName(String name) {
        // Estos nombres terminan en "_block" como parte del propio nombre: no se recortan.
        if (KEEP_BLOCK_NAMES.contains(name)) {
            return name;
        }
        if (name.equals("purpur_pillar")) {
            return "purpur_block";
        }
        String n = name.endsWith("_block") ? name.substring(0, name.length() - "_block".length()) : name;
        if (n.endsWith("_wood") && !n.startsWith("stripped_") && !BARK_WOODS.contains(n)) {
            // El registro llama "Oak Wood" al tronco de Nukkit (el de Java es "oak_log").
            n = n.substring(0, n.length() - "_wood".length()) + "_log";
        }
        return switch (n) {
            case "sign_post" -> "oak_sign";
            case "wall_sign" -> "oak_wall_sign";
            case "wooden_door", "wood_door" -> "oak_door";
            case "hay_bale" -> "hay_block";
            case "unpowered_repeater", "powered_repeater" -> "repeater";
            case "unpowered_comparator", "powered_comparator" -> "comparator";
            case "cocoa_beans" -> "cocoa";
            case "slighty_damaged_anvil" -> "chipped_anvil";
            case "very_damaged_anvil" -> "damaged_anvil";
            default -> n;
        };
    }

    static String blockName(int id) {
        String name = NAMES.get(id);
        if (name == null && id >= 10000) {
            // Block.get(customId) puede devolver INFO_UPDATE cuando ese ID no existe;
            // no debemos confundir ese sustituto con el ID original.
            name = customBlockName(id);
            if (name == null) {
                return "minecraft:legacy_" + id;
            }
            if (name != null && !name.isBlank()) {
                NAMES.put(id, name);
                IDS.putIfAbsent(normalize(name), id);
            }
        }
        if (name == null) {
            try {
                Block block = Block.get(id);
                if (block != null && !(block instanceof cn.nukkit.block.BlockUnknown)) {
                    name = normalize(block.getName());
                    if (!name.isEmpty() && !name.equals("unknown")) {
                        NAMES.put(id, name);
                        IDS.putIfAbsent(name, id);
                    }
                }
            } catch (RuntimeException ignored) {
                // Se conserva el ID numérico si el servidor no puede crear el bloque.
            }
        }
        if (name == null) {
            return "minecraft:legacy_" + id;
        }
        return name.indexOf(':') >= 0 ? name : "minecraft:" + name;
    }

    /** Busca un bloque personalizado por su identificador namespaced. */
    private static Integer customBlockId(String identifier) {
        try {
            Class<?> type = Class.forName("cn.nukkit.block.custom.CustomBlockManager");
            Object manager = type.getMethod("get").invoke(null);
            if (manager == null) return null;
            Object value = type.getMethod("getBlockId", String.class).invoke(manager, identifier);
            if (value instanceof Number number && number.intValue() >= 0) {
                return number.intValue();
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // La versión del servidor puede no incluir el registro de bloques personalizados.
        }
        return null;
    }

    /** Busca el identificador namespaced correspondiente a un ID personalizado. */
    private static String customBlockName(int id) {
        try {
            Class<?> type = Class.forName("cn.nukkit.block.custom.CustomBlockManager");
            Object manager = type.getMethod("get").invoke(null);
            if (manager == null) return null;
            Object value = type.getMethod("getIdentifier", int.class).invoke(manager, id);
            return value instanceof String name && !name.isBlank() ? name : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static Integer numericBlockId(String key) {
        try {
            int id = Integer.parseInt(key);
            if (id < 0) {
                // Igual que Block.get(int): un id negativo -n corresponde al id 255 + n.
                id = 255 - id;
                if (id < 0) return null;
            }
            if (id >= 10000) {
                return customBlockName(id) == null ? null : id;
            }
            Block block = Block.get(id);
            return block == null || block instanceof cn.nukkit.block.BlockUnknown ? null : id;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Override
    public String canonicalId(String input) {
        if (input == null) {
            return null;
        }
        String key = normalize(input);
        Integer id = IDS.get(key);
        if (id == null) {
            id = customBlockId(key);
        }
        if (id == null) {
            id = numericBlockId(key);
        }
        if (id == null) {
            // Permite resolver nombres añadidos al registro después de cargar este plugin.
            refreshRegistry();
            id = IDS.get(key);
            if (id == null) id = customBlockId(key);
            if (id == null) id = numericBlockId(key);
        }
        if (id == null) {
            id = aliasId(key);
        }
        if (id == null) {
            String alias = aliasKey(key);
            if (VARIANTS.containsKey(alias)) {
                return "minecraft:" + alias;
            }
        }
        if (id == null && VARIANTS.containsKey(key)) {
            return "minecraft:" + key;
        }
        return id == null ? null : blockName(id);
    }

    /**
     * Materializa la orientación de un bloque con sus estados Java (facing, half, face, rotation). Nukkit-MOT guarda la
     * orientación en el metadato, así que se traduce a ese metadato; el resto de estados no se modifica.
     */
    @Override
    public Blk getState(String canonicalId, Map<String, String> states, int dataVersion) {
        Blk base = get(canonicalId);
        if (states == null || states.isEmpty() || canonicalId == null) {
            return base;
        }
        String name = orientationName(canonicalId.startsWith("minecraft:")
                ? canonicalId.substring("minecraft:".length()) : canonicalId);
        Integer meta = orientationMeta(name, states);
        if (meta == null) {
            return base;
        }
        Block current;
        if (base instanceof NukkitMotBlk nukkit && !base.unknown()) {
            current = nukkit.nukkitBlock();
        } else if (ORIENTED_IDS.containsKey(name)) {
            // El nombre del registro no coincide siempre con el de Java (esqueletos, portal, calabaza encendida).
            current = Block.get(ORIENTED_IDS.get(name));
        } else {
            return base;
        }
        if (current == null || current instanceof BlockUnknown) {
            return base;
        }
        int targetId = targetId(name, states, current);
        // Los troncos y las columnas de hueso guardan el tipo de material en los bits 0-1; el eje no lo cambia.
        boolean keepsType = name.endsWith("_log") || name.equals("bone_block");
        int value = keepsType ? meta | (current.getDamage() & 0x03) : meta;
        Block placed = Block.get(targetId, value);
        if (placed == null || placed instanceof BlockUnknown || placed.getId() != targetId) {
            return base;
        }
        return new NukkitMotBlk(placed);
    }

    /** Id de Nukkit-MOT que recibe la orientación: los estandartes de pared, las cabezas de pistón pegajoso y el resto. */
    private static int targetId(String name, Map<String, String> states, Block current) {
        // Un estandarte de pared (con facing) usa otro id que el de pie (con rotación).
        boolean banner = name.endsWith("_banner") || name.equals("banner");
        if (banner && states.containsKey("facing")) {
            return BlockID.WALL_BANNER;
        }
        // La cabeza de un pistón pegajoso es otro id en Nukkit-MOT (472).
        if (name.equals("piston_head") && "sticky".equals(states.get("type"))) {
            return BlockID.PISTON_HEAD_STICKY;
        }
        return ORIENTED_IDS.getOrDefault(name, current.getId());
    }

    @Override
    public boolean hasOrientation(String canonicalId, Map<String, String> states) {
        if (canonicalId == null || states == null || states.isEmpty()) {
            return false;
        }
        String name = orientationName(canonicalId.startsWith("minecraft:")
                ? canonicalId.substring("minecraft:".length()) : canonicalId);
        return orientationMeta(name, states) != null;
    }

    /** Metadato de Nukkit-MOT para la orientación Java de una familia conocida; null si no se traduce. */
    static Integer orientationMeta(String name, Map<String, String> states) {
        String facing = states.get("facing");
        if (name.endsWith("_stairs")) {
            // Nukkit: 0 este, 1 oeste, 2 sur, 3 norte; +4 si está boca abajo.
            Integer direction = switch (facing == null ? "" : facing) {
                case "east" -> 0;
                case "west" -> 1;
                case "south" -> 2;
                case "north" -> 3;
                default -> null;
            };
            return direction == null ? null : direction | ("top".equals(states.get("half")) ? 4 : 0);
        }
        if (CHEST_LIKE.contains(name) || name.endsWith("_wall_sign")) {
            // Nukkit: 2 norte, 3 sur, 4 oeste, 5 este (el mismo criterio que el cofre).
            return horizontalIndex(facing);
        }
        if (name.endsWith("_button")) {
            String face = states.get("face");
            Integer meta;
            if ("floor".equals(face)) {
                meta = 1;
            } else if ("ceiling".equals(face)) {
                meta = 0;
            } else {
                meta = horizontalIndex(facing);
            }
            if (meta == null) {
                return null;
            }
            // Nukkit usa el bit 0x08 para el botón presionado.
            return "true".equals(states.get("powered")) ? meta | 8 : meta;
        }
        if (name.equals("torch") || name.equals("redstone_torch") || name.equals("soul_torch")) {
            // Nukkit: 0 de pie; 1 este, 2 oeste, 3 sur, 4 norte (cara de la pared en la que se apoya).
            if (facing == null) {
                return 0;
            }
            return switch (facing) {
                case "east" -> 1;
                case "west" -> 2;
                case "south" -> 3;
                case "north" -> 4;
                default -> null;
            };
        }
        if (name.equals("ladder")) {
            // Nukkit guarda la cara a la que mira la escalera, con el mismo criterio que los carteles de pared.
            return horizontalIndex(facing);
        }
        if (name.endsWith("trapdoor")) {
            // Nukkit: 0 sur, 1 norte, 2 este, 3 oeste (borde de la trampilla abierta); +4 arriba; +8 abierta.
            Integer direction = switch (facing == null ? "" : facing) {
                case "south" -> 0;
                case "north" -> 1;
                case "east" -> 2;
                case "west" -> 3;
                default -> null;
            };
            if (direction == null) {
                return null;
            }
            int meta = direction;
            if ("top".equals(states.get("half"))) {
                meta |= 4;
            }
            if ("true".equals(states.get("open"))) {
                meta |= 8;
            }
            return meta;
        }
        if (name.endsWith("_door")) {
            Integer direction = doorIndex(facing);
            if ("upper".equals(states.get("half"))) {
                // La mitad superior guarda la bisagra (0x10) y la dirección; el bit 0x02 (energizada) se omite
                // porque comparte bits con la dirección.
                int meta = 8;
                if ("right".equals(states.get("hinge"))) {
                    meta |= 0x10;
                }
                if (direction != null) {
                    meta |= direction;
                }
                return meta;
            }
            if (direction == null) {
                return null;
            }
            // La mitad inferior guarda la dirección y si está abierta (0x04).
            return direction | ("true".equals(states.get("open")) ? 4 : 0);
        }
        if (name.endsWith("fence_gate")) {
            Integer direction = doorIndex(facing);
            if (direction == null) {
                return null;
            }
            int meta = direction;
            if ("true".equals(states.get("open"))) {
                meta |= 4;
            }
            if ("true".equals(states.get("in_wall"))) {
                meta |= 8;
            }
            return meta;
        }
        if (name.equals("piston") || name.equals("sticky_piston") || name.equals("piston_head")) {
            // La cabeza de pistón usa el mismo metadato que su pistón (createHead lo copia tal cual).
            if (facing == null || "true".equals(states.get("extended"))) {
                return null;
            }
            // Nukkit guarda la cara hacia el jugador: en horizontal es opuesta a la dirección de empuje.
            return switch (facing) {
                case "up" -> 1;
                case "down" -> 0;
                case "north" -> 3;
                case "south" -> 2;
                case "west" -> 5;
                case "east" -> 4;
                default -> null;
            };
        }
        if (name.endsWith("_bed")) {
            Integer direction = doorIndex(facing);
            if (direction == null) {
                return null;
            }
            // La cabeza es el mismo bloque con el bit 0x08; el pie guarda la dirección hacia la cabeza.
            return "head".equals(states.get("part")) ? direction | 8 : direction;
        }
        if ((name.endsWith("_banner") || name.equals("banner")) && states.containsKey("facing")) {
            // Estandarte de pared: mismo criterio que los carteles de pared.
            return horizontalIndex(facing);
        }
        if (BARK_WOODS.contains(name)) {
            return switch (states.getOrDefault("axis", "y")) {
                case "x" -> 0x10;
                case "z" -> 0x20;
                default -> 0;
            };
        }
        if (name.equals("basalt") || name.equals("polished_basalt")) {
            // Nukkit: y = 0, x = 1, z = 2 (como setPillarAxis).
            return switch (states.getOrDefault("axis", "y")) {
                case "x" -> 1;
                case "z" -> 2;
                default -> 0;
            };
        }
        if (name.equals("quartz_pillar")) {
            // Nukkit: el tipo pilar es 2; los bits de eje son los de los troncos.
            Integer axis = axisBits(states.getOrDefault("axis", "y"));
            return axis == null ? null : 2 | axis;
        }
        if (name.endsWith("_glazed_terracotta")) {
            return faceIndex(facing);
        }
        if ((name.endsWith("_log") && !name.startsWith("stripped_")) || name.equals("hay_block")
                || name.equals("bone_block")) {
            // Nukkit: bits 2-3 del eje (x = 4, z = 8, y = 0). El tipo de material lo une getState.
            return axisBits(states.get("axis"));
        }
        if (name.equals("purpur_block")) {
            // Columna de púrpura: el tipo pilar es 2 y el eje va en los bits 2-3 (como en la colocación de Nukkit).
            Integer axis = axisBits(states.get("axis"));
            return axis == null ? null : 2 | axis;
        }
        if (name.equals("lever")) {
            if (facing == null) {
                return null;
            }
            // Nukkit: 0 abajo (x), 1 este, 2 oeste, 3 sur, 4 norte, 5 arriba (z), 6 arriba (x), 7 abajo (z); +8 encendida.
            String face = states.get("face");
            boolean xAxis = "east".equals(facing) || "west".equals(facing);
            Integer base;
            if ("floor".equals(face)) {
                base = xAxis ? 6 : 5;
            } else if ("ceiling".equals(face)) {
                base = xAxis ? 0 : 7;
            } else {
                base = switch (facing) {
                    case "east" -> 1;
                    case "west" -> 2;
                    case "south" -> 3;
                    case "north" -> 4;
                    default -> null;
                };
            }
            if (base == null) {
                return null;
            }
            return "true".equals(states.get("powered")) ? base | 8 : base;
        }
        if (name.equals("rail") || name.equals("powered_rail") || name.equals("detector_rail")
                || name.equals("activator_rail")) {
            Integer shape = railShape(states.get("shape"));
            if (shape == null) {
                return null;
            }
            if (name.equals("rail")) {
                // El riel simple no tiene estado energizado: su metadato completo (0-9) es la forma.
                return shape;
            }
            // Los rieles con energía leen solo los bits 0-2 y usan el 0x08 para activarse: las curvas 8 y 9 no caben.
            if (shape >= 8) {
                return null;
            }
            return "true".equals(states.get("powered")) ? shape | 8 : shape;
        }
        if (name.equals("anvil") || name.equals("chipped_anvil") || name.equals("damaged_anvil")) {
            // Nukkit: el desgaste del yunque va en los bits 0x04 (ligeramente) y 0x08 (muy dañado).
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            int wear = name.equals("chipped_anvil") ? 4 : name.equals("damaged_anvil") ? 8 : 0;
            return d | wear;
        }
        if (name.equals("lectern")) {
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            return "true".equals(states.get("has_book")) ? d | 4 : d;
        }
        if (name.equals("campfire") || name.equals("soul_campfire")) {
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            return "false".equals(states.get("lit")) ? d | 4 : d;
        }
        if (name.equals("end_portal_frame")) {
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            return "true".equals(states.get("eye")) ? d | 4 : d;
        }
        if (name.equals("tripwire_hook")) {
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            int meta = d;
            if ("true".equals(states.get("attached"))) {
                meta |= 4;
            }
            if ("true".equals(states.get("powered"))) {
                meta |= 8;
            }
            return meta;
        }
        if (name.equals("cocoa")) {
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            return d | (Math.min(Math.max(intState(states, "age", 0), 0), 2) << 2);
        }
        if (name.equals("carved_pumpkin") || name.equals("jack_o_lantern")) {
            // La calabaza tallada y la encendida (linterna de calabaza) comparten dirección.
            return doorIndex(facing);
        }
        if (name.equals("dispenser")) {
            // Nukkit: la cara de salida en el índice de cara (abajo 0, arriba 1, horizontal 2-5); 0x08 = activado.
            Integer f = faceIndex(facing);
            if (f == null) {
                return null;
            }
            return "true".equals(states.get("triggered")) ? f | 8 : f;
        }
        if (name.equals("dropper")) {
            // El dropper de Nukkit solo guarda la cara de salida (su estado activado no va en el metadato).
            return faceIndex(facing);
        }
        if (name.equals("nether_portal")) {
            // Nukkit: 1 eje x, 2 eje z (los mismos valores que PortalBuilder al crear el portal).
            return switch (states.getOrDefault("axis", "")) {
                case "x" -> 1;
                case "z" -> 2;
                default -> null;
            };
        }
        if (name.equals("skeleton_skull")) {
            // En el suelo la rotación va en el NBT ("Rot"), que el metadato no guarda: solo se conserva la cara UP.
            return 1;
        }
        if (name.equals("skeleton_wall_skull")) {
            return faceIndex(facing);
        }
        if (name.equals("end_rod")) {
            if (facing == null) {
                return null;
            }
            // Mismo criterio que la colocación de Nukkit: la vara apunta hacia la cara en la que se apoya.
            return switch (facing) {
                case "up" -> 1;
                case "down" -> 0;
                case "north" -> 3;
                case "south" -> 2;
                case "west" -> 5;
                case "east" -> 4;
                default -> null;
            };
        }
        if (name.equals("hopper")) {
            Integer f = faceIndex(facing);
            if (f == null) {
                return null;
            }
            // Nukkit: la tolva apagada usa el bit 0x08.
            return "false".equals(states.get("enabled")) ? f | 8 : f;
        }
        if (name.equals("observer")) {
            Integer f = faceIndex(facing);
            if (f == null) {
                return null;
            }
            return "true".equals(states.get("powered")) ? f | 8 : f;
        }
        if (name.equals("cauldron")) {
            // Nukkit: el nivel de agua va en los bits 1-2 (0x06).
            return Math.min(Math.max(intState(states, "level", 0), 0), 3) << 1;
        }
        if (name.equals("repeater")) {
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            // Nukkit: el retardo va en los bits 2-3 (retardo - 1).
            int delay = Math.min(Math.max(intState(states, "delay", 1), 1), 4);
            return d | ((delay - 1) << 2);
        }
        if (name.equals("comparator")) {
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            return "subtract".equals(states.get("mode")) ? d | 4 : d;
        }
        if (name.equals("grindstone") || name.equals("bell")) {
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            // Nukkit: el tipo de montaje va en los bits 2-3 (0 de pie, 1 colgado, 2 de costado).
            int attachment = switch (states.getOrDefault("face", "floor")) {
                case "ceiling" -> 1;
                case "wall" -> 2;
                default -> 0;
            };
            return d | (attachment << 2);
        }
        if (name.equals("chiseled_bookshelf")) {
            Integer d = doorIndex(facing);
            if (d == null) {
                return null;
            }
            // Nukkit: la dirección va en los bits 6-7 y cada libro en un bit de los 0-5.
            int books = 0;
            for (int i = 0; i < 6; i++) {
                if ("true".equals(states.get("slot_" + i + "_occupied"))) {
                    books |= 1 << i;
                }
            }
            return (d << 6) | books;
        }
        if (name.endsWith("_sign") || name.endsWith("_banner") || name.equals("banner")) {
            // Carteles y estandartes de pie: el metadato es la rotación 0..15.
            try {
                int rotation = Integer.parseInt(String.valueOf(states.get("rotation")));
                return rotation >= 0 && rotation <= 15 ? rotation : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /** Maderas de corteza de Nukkit-MOT (no son troncos): su eje va en los bits 0x10 (x) y 0x20 (z). */
    private static final Set<String> BARK_WOODS = Set.of("mangrove_wood", "cherry_wood", "pale_oak_wood", "poplar_wood");

    private static final Set<String> CHEST_LIKE = Set.of(
            "chest", "trapped_chest", "ender_chest", "furnace", "lit_furnace");

    /** Nombres Java que terminan en "_block" como parte del nombre (no es el sufijo del registro). */
    private static final Set<String> KEEP_BLOCK_NAMES = Set.of("hay_block", "bone_block", "purpur_block");

    /** Id de Nukkit-MOT para los bloques cuyo nombre de registro no se localiza por el nombre Java. */
    private static final Map<String, Integer> ORIENTED_IDS = Map.of(
            "bone_block", BlockID.BONE_BLOCK,
            "purpur_block", BlockID.PURPUR_BLOCK,
            "nether_portal", BlockID.NETHER_PORTAL,
            "jack_o_lantern", BlockID.LIT_PUMPKIN,
            "skeleton_skull", BlockID.SKULL_BLOCK,
            "skeleton_wall_skull", BlockID.SKULL_BLOCK,
            "piston_head", BlockID.PISTON_HEAD);

    /** Índice de cara de Nukkit: abajo 0, arriba 1, norte 2, sur 3, oeste 4, este 5. */
    private static Integer faceIndex(String facing) {
        if (facing == null) {
            return null;
        }
        return switch (facing) {
            case "down" -> 0;
            case "up" -> 1;
            case "north" -> 2;
            case "south" -> 3;
            case "west" -> 4;
            case "east" -> 5;
            default -> null;
        };
    }

    /** Forma del riel en Nukkit-MOT (cn.nukkit.utils.Rail.Orientation): las curvas van de 6 a 9. */
    private static Integer railShape(String shape) {
        if (shape == null) {
            return null;
        }
        return switch (shape) {
            case "north_south" -> 0;
            case "east_west" -> 1;
            case "ascending_east" -> 2;
            case "ascending_west" -> 3;
            case "ascending_north" -> 4;
            case "ascending_south" -> 5;
            case "south_east" -> 6;
            case "south_west" -> 7;
            case "north_west" -> 8;
            case "north_east" -> 9;
            default -> null;
        };
    }

    private static Integer axisBits(String axis) {
        if (axis == null) {
            return null;
        }
        return switch (axis) {
            case "y" -> 0;
            case "x" -> 4;
            case "z" -> 8;
            default -> null;
        };
    }

    private static int intState(Map<String, String> states, String key, int fallback) {
        try {
            return Integer.parseInt(states.get(key));
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /** Dirección horizontal de puertas, portones y camas en Nukkit: 0 sur, 1 oeste, 2 norte, 3 este. */
    private static Integer doorIndex(String facing) {
        if (facing == null) {
            return null;
        }
        return switch (facing) {
            case "south" -> 0;
            case "west" -> 1;
            case "north" -> 2;
            case "east" -> 3;
            default -> null;
        };
    }

    private static Integer horizontalIndex(String facing) {
        if (facing == null) {
            return null;
        }
        return switch (facing) {
            case "north" -> 2;
            case "south" -> 3;
            case "west" -> 4;
            case "east" -> 5;
            default -> null;
        };
    }

    /**
     * Equivalencias directas por id numérico de Java pre-1.13 (madera, losas de madera y carteles), con el
     * metadato traducido al de Nukkit-MOT. El eje de los troncos no se conserva: solo el tipo de madera.
     */
    @Override
    public Blk legacy(int javaId, int metadata) {
        int nukkitId;
        int damage;
        switch (javaId) {
            case 5 -> {
                if (metadata < 0 || metadata > 5) {
                    return null;
                }
                nukkitId = BlockID.PLANKS;
                damage = metadata;
            }
            case 17 -> {
                // Los bits 2-3 son el eje del tronco y deben conservarse.
                nukkitId = BlockID.WOOD;
                damage = metadata & 0x0F;
            }
            case 118 -> {
                // Caldera pre-1.13: el nivel de agua va en los bits 0-1; en Nukkit-MOT, en los bits 1-2.
                nukkitId = BlockID.CAULDRON_BLOCK;
                damage = (metadata & 0x03) << 1;
            }
            case 126 -> {
                nukkitId = BlockID.WOODEN_SLAB;
                damage = metadata & 0x0F;
            }
            case 125 -> {
                nukkitId = BlockID.DOUBLE_WOODEN_SLAB;
                damage = metadata & 0x07;
            }
            case 63 -> {
                nukkitId = BlockID.SIGN_POST;
                damage = metadata & 0x0F;
            }
            // Concreto (251) y concreto en polvo (252) de Java: en Nukkit-MOT son los ids 236 y 237.
            case 251 -> {
                if (metadata < 0 || metadata > 15) {
                    return null;
                }
                nukkitId = BlockID.CONCRETE;
                damage = metadata;
            }
            case 252 -> {
                if (metadata < 0 || metadata > 15) {
                    return null;
                }
                nukkitId = BlockID.CONCRETE_POWDER;
                damage = metadata;
            }
            // En Java 188-192 son vallas de madera; en Nukkit-MOT esos ids son bloques de comando y cristales.
            case 188 -> {
                nukkitId = 85;
                damage = 1;
            }
            case 189 -> {
                nukkitId = 85;
                damage = 2;
            }
            case 190 -> {
                nukkitId = 85;
                damage = 3;
            }
            case 191 -> {
                nukkitId = 85;
                damage = 5;
            }
            case 192 -> {
                nukkitId = 85;
                damage = 4;
            }
            default -> {
                // El resto usa la numeración legacy de Nukkit-MOT, que coincide con la de Java en la mayoría de bloques.
                if (javaId < 0 || javaId > 255) {
                    return null;
                }
                nukkitId = javaId;
                damage = metadata;
            }
        }
        try {
            Block block = Block.get(nukkitId, damage);
            // Nukkit-MOT devuelve otro bloque (p. ej. INFO_UPDATE) si el id no existe: eso no es una equivalencia.
            if (block == null || block instanceof cn.nukkit.block.BlockUnknown || block.getId() != nukkitId) {
                return null;
            }
            return new NukkitMotBlk(block);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public Blk get(String canonicalId) {
        if (canonicalId == null) {
            return null;
        }
        String key = normalize(canonicalId);
        Integer id = IDS.get(key);
        if (id == null) {
            id = customBlockId(key);
        }
        if (id == null) {
            id = numericBlockId(key);
        }
        if (id == null) {
            refreshRegistry();
            id = IDS.get(key);
            if (id == null) id = customBlockId(key);
            if (id == null) id = numericBlockId(key);
        }
        if (id == null) {
            id = aliasId(key);
        }
        if (id == null) {
            Integer packed = VARIANTS.get(aliasKey(key));
            if (packed == null) {
                return null;
            }
            Block variant = Block.get(packed >> 4, packed & 0x0F);
            return variant == null || variant instanceof cn.nukkit.block.BlockUnknown
                    ? null : new NukkitMotBlk(variant);
        }
        Block block = Block.get(id);
        return block == null || block instanceof cn.nukkit.block.BlockUnknown
                ? null : new NukkitMotBlk(block);
    }

    private static boolean registeredId(int id) {
        // Keep signed legacy aliases consistent with Block.get(int).
        if (id < 0) {
            id = 255 - id;
        }
        if (id >= 10000) {
            return customBlockName(id) != null;
        }
        Class<?>[] registered = Block.list;
        return registered != null && id >= 0 && id < registered.length && registered[id] != null;
    }

    @Override
    public boolean registered(String id) {
        if (id == null) {
            return false;
        }
        String key = normalize(id);
        Integer blockId = IDS.get(key);
        if (blockId == null) {
            blockId = customBlockId(key);
        }
        if (blockId == null) {
            blockId = numericBlockId(key);
        }
        if (blockId == null) {
            refreshRegistry();
            blockId = IDS.get(key);
            if (blockId == null) {
                blockId = customBlockId(key);
            }
            if (blockId == null) {
                blockId = numericBlockId(key);
            }
        }
        // BlockID contains legacy aliases for IDs that may not have an actual Block class.
        // Only Block.list (or Nukkit-MOT's custom registry) establishes a valid block.
        if (blockId == null) {
            blockId = aliasId(key);
        }
        if (blockId == null) {
            return VARIANTS.containsKey(aliasKey(key));
        }
        return registeredId(blockId);
    }

    static int itemId(String input) {
        String key = normalize(input);
        // Compatibilidad con el ID legacy estable del hacha de madera en Bedrock/Nukkit.
        if (key.equals("wooden_axe")) {
            try {
                Class<?> type = Class.forName("cn.nukkit.item.ItemID");
                return type.getField("WOODEN_AXE").getInt(null);
            } catch (ReflectiveOperationException ignored) {
                return 271;
            }
        }
        try {
            Class<?> type = Class.forName("cn.nukkit.item.ItemID");
            return type.getField(key.toUpperCase(Locale.ROOT)).getInt(null);
        } catch (ReflectiveOperationException ex) {
            return -1;
        }
    }

    static String itemName(int id) {
        if (id == 271) {
            return "wooden_axe";
        }
        try {
            Class<?> type = Class.forName("cn.nukkit.item.ItemID");
            for (Field field : type.getFields()) {
                if (field.getType() == int.class && field.getInt(null) == id) {
                    return normalize(field.getName());
                }
            }
        } catch (ReflectiveOperationException ignored) {
            // Se usa el ID numérico cuando no existe un nombre legacy.
        }
        return "legacy_" + id;
    }
}
