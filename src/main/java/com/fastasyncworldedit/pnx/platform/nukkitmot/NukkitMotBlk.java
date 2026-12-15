package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockUnknown;
import com.fastasyncworldedit.pnx.platform.Blk;
import java.util.Collections;
import java.util.Map;

final class NukkitMotBlk implements Blk {
    private final Block block;
    NukkitMotBlk(Block block) { this.block = block; }
    Block handle() { return block; }

    @Override public String id() { return NukkitMotBlocks.blockName(block.getId()); }
    @Override public String diagnosticId() {
        return unknown()
                ? id() + " [id=" + block.getId() + ", meta=" + block.getDamage() + "]"
                : id() + " [id=" + block.getId() + "]";
    }
    @Override public Map<String, String> states() { return Collections.emptyMap(); }
    @Override public boolean unknown() {
        return block instanceof BlockUnknown
                || block.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT).contains("unknown");
    }
    @Override public long runtimeKey() { return block.getFullId(); }
}
