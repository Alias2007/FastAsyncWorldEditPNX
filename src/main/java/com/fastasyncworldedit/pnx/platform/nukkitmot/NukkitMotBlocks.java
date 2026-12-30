package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockID;
import com.fastasyncworldedit.pnx.platform.Blk;
import com.fastasyncworldedit.pnx.platform.Blocks;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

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
        return s.startsWith("block_") ? s.substring(6) : s;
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
        if (id == null && VARIANTS.containsKey(key)) {
            return "minecraft:" + key;
        }
        return id == null ? null : blockName(id);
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
                nukkitId = BlockID.WOOD;
                damage = metadata & 0x03;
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
            Integer packed = VARIANTS.get(key);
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
            return VARIANTS.containsKey(key);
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
