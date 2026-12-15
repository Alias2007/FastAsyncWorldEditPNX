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
    private static final Map<String, Integer> IDS = new HashMap<>();
    private static final Map<Integer, String> NAMES = new HashMap<>();

    static {
        for (Field field : BlockID.class.getFields()) {
            try {
                if (Modifier.isStatic(field.getModifiers()) && field.getType() == int.class) {
                    int id = field.getInt(null);
                    String key = normalize(field.getName());
                    IDS.putIfAbsent(key, id);
                    NAMES.putIfAbsent(id, key);
                }
            } catch (ReflectiveOperationException ignored) { }
        }
        for (int id = 0; id < 512; id++) {
            Block block = Block.get(id);
            if (block != null && !block.getClass().getSimpleName().contains("Unknown")) {
                String key = normalize(block.getName());
                IDS.putIfAbsent(key, id);
                NAMES.putIfAbsent(id, key);
            }
        }
    }

    NukkitMotBlocks() { }

    static String normalize(String name) {
        String s = name.toLowerCase(Locale.ROOT).replace("minecraft:", "")
                .replace(' ', '_').replace('-', '_');
        return s.startsWith("block_") ? s.substring(6) : s;
    }

    static String blockName(int id) {
        return "minecraft:" + NAMES.getOrDefault(id, "legacy_" + id);
    }

    @Override public String canonicalId(String input) {
        if (input == null) return null;
        String key = normalize(input);
        Integer id = IDS.get(key);
        return id == null ? null : blockName(id);
    }

    @Override public Blk get(String canonicalId) {
        if (canonicalId == null) return null;
        Integer id = IDS.get(normalize(canonicalId));
        if (id == null) return null;
        Block block = Block.get(id);
        return block == null ? null : new NukkitMotBlk(block);
    }

    @Override public boolean registered(String id) {
        return id != null && IDS.containsKey(normalize(id));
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
}
