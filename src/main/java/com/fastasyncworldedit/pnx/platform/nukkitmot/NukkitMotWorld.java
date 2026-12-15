package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockUnknown;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.generic.BaseFullChunk;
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
        return block(x, y, z, 0);
    }

    @Override public Blk block(int x, int y, int z, int layer) {
        if (!inYRange(y) || layer < 0 || layer > maxBlockLayer()) return null;
        BaseFullChunk chunk = level.getChunk(x >> 4, z >> 4, false);
        if (chunk == null) return null;

        // Read the raw stored ID/meta before Nukkit materialises the Block object.
        // For an unknown custom ID, some server versions substitute INFO_UPDATE,
        // which otherwise hides the original corrupt ID from the scanner.
        int fullId = chunk.getFullBlock(x & 0x0f, y, z & 0x0f, layer);
        int rawId = fullId >> Block.DATA_BITS;
        int expectedId = rawId < 0 ? 255 - rawId : rawId;
        int rawMeta = fullId & Block.DATA_MASK;
        Block block = level.getBlock(x, y, z, layer, false);
        if (block == null) return null;
        if (block.getId() != expectedId || block.getDamage() != rawMeta) {
            return new NukkitMotBlk(new BlockUnknown(expectedId, rawMeta));
        }
        return new NukkitMotBlk(block);
    }

    @Override public boolean setBlock(int x, int y, int z, Blk block) {
        return setBlock(x, y, z, 0, block);
    }

    @Override public boolean setBlock(int x, int y, int z, int layer, Blk block) {
        if (!(block instanceof NukkitMotBlk mot) || !inYRange(y)
                || layer < 0 || layer > maxBlockLayer()) return false;
        try {
            return level.setBlock(x, y, z, layer, mot.handle().clone(), false, false);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override public int maxBlockLayer() {
        return Math.max(0, level.getProvider().getMaximumLayer());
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
