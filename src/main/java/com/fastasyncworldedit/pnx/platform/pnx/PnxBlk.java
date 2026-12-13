package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.platform.Blk;
import org.powernukkitx.block.Block;
import org.powernukkitx.block.BlockUnknown;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Bloque de PNX visto desde el núcleo. Para un bloque roto, el id y los estados son los que guardó el mundo. */
final class PnxBlk implements Blk {

    private final Block handle;
    private final String originalName;
    private final Map<String, String> originalStates;

    PnxBlk(Block handle) {
        this.handle = handle;
        boolean broken = handle instanceof BlockUnknown;
        this.originalName = broken ? PnxNbt.originalName(handle) : null;
        this.originalStates = broken ? PnxNbt.originalStates(handle) : Collections.emptyMap();
    }

    @Override
    public String id() {
        return originalName != null ? originalName : handle.getId();
    }

    @Override
    public Map<String, String> states() {
        return originalStates;
    }

    @Override
    public boolean unknown() {
        return handle instanceof BlockUnknown;
    }

    @Override
    public long runtimeKey() {
        return ((long) handle.getRuntimeId() << 32) ^ (handle.getId().hashCode() & 0xFFFFFFFFL);
    }

    /** Copia del bloque nativo para escribirlo en un mundo. */
    Block nativeCopy() {
        return handle.clone();
    }

    /** Bloque nativo tal cual lo devuelve PNX (solo lectura). */
    Block handle() {
        return handle;
    }
}
