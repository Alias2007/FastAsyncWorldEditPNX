package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.level.Level;
import cn.nukkit.math.Vector3;
import com.fastasyncworldedit.pnx.platform.Blk;
import com.fastasyncworldedit.pnx.platform.ChunkStore;
import com.fastasyncworldedit.pnx.platform.World;

public final class NukkitMotWorld implements World {
    private final Level level;
    private final ChunkStore chunks;

    NukkitMotWorld(Level level) {
        this.level = level;
        this.chunks = new NukkitMotChunks(level);
    }

    Level handle() { return level; }

    @Override public String name() { return level.getName(); }

    @Override public Blk block(int x, int y, int z) {
        if (!inYRange(y)) return null;
        cn.nukkit.block.Block block = level.getBlock(x, y, z, false);
        return block == null ? null : new NukkitMotBlk(block);
    }

    @Override public boolean setBlock(int x, int y, int z, Blk block) {
        if (!(block instanceof NukkitMotBlk mot) || !inYRange(y)) return false;
        try {
            return level.setBlock(new Vector3(x, y, z), mot.handle().clone(), false, false);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override public boolean inYRange(int y) {
        return y >= level.getMinBlockY() && y <= level.getMaxBlockY();
    }

    @Override public void prepareChunk(int chunkX, int chunkZ) {
        level.getChunk(chunkX, chunkZ, true);
    }

    @Override public int[] safeSpawn() {
        cn.nukkit.math.Vector3 spawn = level.getSafeSpawn();
        return new int[]{spawn.getFloorX(), spawn.getFloorY(), spawn.getFloorZ()};
    }

    @Override public ChunkStore chunks() { return chunks; }
}
