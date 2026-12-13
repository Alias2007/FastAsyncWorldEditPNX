package com.fastasyncworldedit.pnx.platform.pnx;

import org.powernukkitx.block.Block;
import org.powernukkitx.block.BlockState;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lee el nombre y los estados originales que PNX guarda en un bloque roto. NbtMap (org.cloudburstmc.nbt) no está en
 * el classpath de compilación, así que sus métodos se buscan por reflexión. Si alguno no existe, se devuelve vacío.
 */
final class PnxNbt {

    private static final Method GET_TAG;
    private static final Method GET_COMPOUND;
    private static final Method GET_STRING;

    static {
        Method tag = null;
        Method compound = null;
        Method string = null;
        try {
            Class<?> nbt = Class.forName("org.cloudburstmc.nbt.NbtMap");
            tag = BlockState.class.getMethod("getBlockStateTag");
            compound = nbt.getMethod("getCompound", String.class);
            string = nbt.getMethod("getString", String.class);
        } catch (ReflectiveOperationException | RuntimeException e) {
            tag = null;
            compound = null;
            string = null;
        }
        GET_TAG = tag;
        GET_COMPOUND = compound;
        GET_STRING = string;
    }

    private PnxNbt() {
    }

    /** Nombre original (p. ej. "minecraft:grass_path") del bloque roto, o null si no lo tiene. */
    static String originalName(Block broken) {
        if (GET_TAG == null) {
            return null;
        }
        try {
            BlockState state = broken.getBlockState();
            if (state == null) {
                return null;
            }
            Object inner = GET_COMPOUND.invoke(GET_TAG.invoke(state), "Block");
            Object name = GET_STRING.invoke(inner, "name");
            return name instanceof String s && !s.isEmpty() ? s : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Estados originales del bloque roto ("Block" → "states"), o vacío. */
    static Map<String, String> originalStates(Block broken) {
        if (GET_TAG == null) {
            return Map.of();
        }
        try {
            BlockState state = broken.getBlockState();
            if (state == null) {
                return Map.of();
            }
            Object inner = GET_COMPOUND.invoke(GET_TAG.invoke(state), "Block");
            Object states = GET_COMPOUND.invoke(inner, "states");
            if (!(states instanceof Map<?, ?> map)) {
                return Map.of();
            }
            Map<String, String> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
            }
            return out;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return Map.of();
        }
    }
}
