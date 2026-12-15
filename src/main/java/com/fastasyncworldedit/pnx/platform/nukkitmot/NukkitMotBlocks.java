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

final class NukkitMotBlocks implements Blocks {
    private final Map<String, Integer> ids = new HashMap<>();
    private final Map<Integer, String> names = new HashMap<>();

    NukkitMotBlocks() {
        for (Field field : BlockID.class.getFields()) {
            try {
                if (Modifier.isStatic(field.getModifiers()) && field.getType() == int.class) {
                    int id = field.getInt(null);
                    String key = normalize(field.getName());
                    ids.putIfAbsent(key, id);
                    names.putIfAbsent(id, key);
                }
            } catch (ReflectiveOperationException ignored) { }
        }
        for (int id = 0; id < 512; id++) {
            Block block = Block.get(id);
            if (block != null && !block.getClass().getSimpleName().contains("Unknown")) {
                String key = normalize(block.getName());
                ids.putIfAbsent(key, id);
                names.putIfAbsent(id, key);
            }
        }
    }

    private static String normalize(String name) {
        String s = name.toLowerCase(Locale.ROOT).replace("minecraft:", "")
                .replace(' ', '_').replace('-', '_');
        return s.startsWith("block_") ? s.substring(6) : s;
    }

    @Override public String canonicalId(String input) {
        if (input == null) return null;
        String key = normalize(input);
        return ids.containsKey(key) ? "minecraft:" + names.get(ids.get(key)) : null;
    }

    @Override public Blk get(String canonicalId) {
        if (canonicalId == null) return null;
        Integer id = ids.get(normalize(canonicalId));
        if (id == null) return null;
        Block block = Block.get(id);
        return block == null ? null : new NukkitMotBlk(block, names.get(id));
    }

    @Override public boolean registered(String id) {
        return id != null && ids.containsKey(normalize(id));
    }

    static int itemId(String input) {
        try {
            Class<?> type = Class.forName("cn.nukkit.item.ItemID");
            String key = normalize(input).toUpperCase(Locale.ROOT);
            return type.getField(key).getInt(null);
        } catch (ReflectiveOperationException ex) {
            return -1;
        }
    }

    static String itemName(int id) {
        try {
            Class<?> type = Class.forName("cn.nukkit.item.ItemID");
            for (Field field : type.getFields()) {
                if (field.getType() == int.class && field.getInt(null) == id) {
                    return normalize(field.getName());
                }
            }
        } catch (ReflectiveOperationException ignored) { }
        return "legacy_" + id;
    }

    static String blockName(int id) {
        return "minecraft:" + new NukkitMotBlocks().names.getOrDefault(id, "legacy_" + id);
    }
}
