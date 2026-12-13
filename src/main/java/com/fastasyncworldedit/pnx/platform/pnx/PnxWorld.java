package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.platform.Blk;
import com.fastasyncworldedit.pnx.platform.ChunkStore;
import com.fastasyncworldedit.pnx.platform.World;
import org.powernukkitx.block.Block;
import org.powernukkitx.level.Level;
import org.powernukkitx.level.Position;

/** Mundo de PNX. */
final class PnxWorld implements World {

    private final Level level;
    private final ChunkStore chunks;

    PnxWorld(Level level) {
        this.level = level;
        this.chunks = new PnxChunks(level.getProvider());
    }

    /** Mundo nativo, para quien necesite la API de PNX dentro del adaptador. */
    Level level() {
        return level;
    }

    @Override
    public String name() {
        return level.getName();
    }

    @Override
    public Blk block(int x, int y, int z) {
        Block block = level.getBlock(x, y, z, 0, false);
        return block == null ? null : new PnxBlk(block);
    }

    @Override
    public boolean setBlock(int x, int y, int z, Blk block) {
        if (!(block instanceof PnxBlk pnx)) {
            return false;
        }
        try {
            return level.setBlock(x, y, z, pnx.nativeCopy(), false, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean inYRange(int y) {
        return level.isYInRange(y);
    }

    @Override
    public void prepareChunk(int chunkX, int chunkZ) {
        try {
            level.getOrGenerateChunk(chunkX, chunkZ);
        } catch (RuntimeException ignored) {
            // Si el chunk no se puede generar, la escritura sigue y los bloques que no entren se cuentan como fallidos.
        }
    }

    @Override
    public int[] safeSpawn() {
        Position spawn = level.getSafeSpawn();
        return new int[]{spawn.getFloorX(), spawn.getFloorY(), spawn.getFloorZ()};
    }

    @Override
    public ChunkStore chunks() {
        return chunks;
    }
}
