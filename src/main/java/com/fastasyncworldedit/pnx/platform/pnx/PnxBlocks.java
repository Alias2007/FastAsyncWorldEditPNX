package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.platform.Blk;
import com.fastasyncworldedit.pnx.platform.Blocks;
import org.powernukkitx.block.Block;
import org.powernukkitx.registry.Registries;

/** Registro de bloques de PNX. */
final class PnxBlocks implements Blocks {

    @Override
    public String canonicalId(String input) {
        String id = input.contains(":") ? input : "minecraft:" + input;
        return registered(id) ? id : null;
    }

    @Override
    public Blk get(String canonicalId) {
        if (canonicalId == null || !registered(canonicalId)) {
            return null;
        }
        Block block = Block.get(canonicalId);
        return block == null ? null : new PnxBlk(block);
    }

    @Override
    public boolean registered(String id) {
        return Registries.BLOCK.getKeySet().contains(id);
    }
}
