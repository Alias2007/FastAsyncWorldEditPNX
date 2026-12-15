package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.block.Block;
import com.fastasyncworldedit.pnx.platform.Blk;
import java.util.Collections;
import java.util.Map;
import java.util.Locale;

final class NukkitMotBlk implements Blk {
    private final Block block;
    NukkitMotBlk(Block block) { this.block = block; }
    Block handle() { return block; }

    @Override public String id() {
        String name = block.getName().toLowerCase(Locale.ROOT)
                .replace(' ', '_').replace('-', '_');
        return "minecraft:" + name;
    }
    @Override public Map<String, String> states() { return Collections.emptyMap(); }
    @Override public boolean unknown() {
        return block.getClass().getSimpleName().toLowerCase(Locale.ROOT).contains("unknown");
    }
    @Override public long runtimeKey() { return block.getFullId(); }
}
