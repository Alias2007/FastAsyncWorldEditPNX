package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockUnknown;
import com.fastasyncworldedit.pnx.platform.Blk;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.cloudburstmc.nbt.NbtMap;

/**
 * Bloque de Nukkit-MOT. Hay dos casos:
 * <ul>
 *   <li>Un bloque que el servidor conoce: se lee tal cual del nivel.</li>
 *   <li>Un estado del mundo que el servidor no conoce. Al cargar el chunk, Nukkit lo cambia por INFO_UPDATE y el id
 *       original se pierde. El nombre original sigue en la paleta del chunk, y se guarda aquí para reportarlo y
 *       repararlo.</li>
 * </ul>
 */
final class NukkitMotBlk implements Blk {
    private static final String UNNAMED = "(sin nombre)";

    /** Bloque que Nukkit puso en lugar del estado no conocido (INFO_UPDATE), o un bloque normal. */
    private final Block block;
    /** Nombre original del estado no conocido, o null si el servidor sí conoce el bloque. */
    private final String originalName;
    private final Map<String, String> originalStates;

    /** Bloque de Nukkit-MOT que respalda este adaptador, con su metadato real. */
    Block nukkitBlock() {
        return block;
    }

    NukkitMotBlk(Block block) {
        this(block, null, Collections.emptyMap());
    }

    private NukkitMotBlk(Block block, String originalName, Map<String, String> originalStates) {
        this.block = block;
        this.originalName = originalName;
        this.originalStates = originalStates;
    }

    /**
     * Estado que el servidor no conoce. {@code placeholder} es el bloque que Nukkit puso en su lugar.
     *
     * @param vanillaState estado guardado en el mundo: nombre y mapa "states"
     */
    static NukkitMotBlk unsupported(Block placeholder, NbtMap vanillaState) {
        String name = vanillaState == null ? null : vanillaState.getString("name");
        return new NukkitMotBlk(placeholder, name == null ? UNNAMED : name, statesOf(vanillaState));
    }

    /** Estados de un estado guardado como texto. Vacío si no tiene. */
    static Map<String, String> statesOf(NbtMap vanillaState) {
        if (vanillaState == null) {
            return Collections.emptyMap();
        }
        NbtMap states = vanillaState.getCompound("states");
        if (states == null || states.size() == 0) {
            return Collections.emptyMap();
        }
        Map<String, String> text = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : states.entrySet()) {
            text.put(entry.getKey(), String.valueOf(entry.getValue()));
        }
        return text;
    }

    Block handle() {
        return block;
    }

    @Override
    public String id() {
        return originalName != null ? originalName : NukkitMotBlocks.blockName(block.getId());
    }

    @Override
    public String diagnosticId() {
        if (originalName != null) {
            return originalName + " [sin soporte en el servidor]";
        }
        return unknown()
                ? id() + " [id=" + block.getId() + ", meta=" + block.getDamage() + "]"
                : id() + " [id=" + block.getId() + "]";
    }

    @Override
    public Map<String, String> states() {
        return originalName != null ? originalStates : Collections.emptyMap();
    }

    @Override
    public boolean unknown() {
        return originalName != null
                || block instanceof BlockUnknown
                || block.getClass().getSimpleName().toLowerCase(Locale.ROOT).contains("unknown");
    }

    @Override
    public long runtimeKey() {
        if (originalName == null) {
            return block.getFullId();
        }
        return ((long) originalName.hashCode() << 32) ^ (originalStates.hashCode() & 0xFFFFFFFFL);
    }
}
