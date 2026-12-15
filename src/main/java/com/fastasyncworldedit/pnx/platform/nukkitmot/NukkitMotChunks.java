package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.level.Level;
import cn.nukkit.level.format.generic.BaseFullChunk;
import com.fastasyncworldedit.pnx.platform.ChunkStore;

final class NukkitMotChunks implements ChunkStore {
    private final Level level;
    NukkitMotChunks(Level level) { this.level = level; }

    @Override public boolean load(int x, int z) { return level.getChunk(x, z, false) != null; }
    @Override public boolean isLoaded(int x, int z) { return level.isChunkLoaded(x, z); }

    @Override public int[] nonEmptySections(int x, int z) {
        BaseFullChunk chunk = level.getChunk(x, z, false);
        if (chunk == null) return null;
        int min = level.getMinBlockY() >> 4;
        int max = level.getMaxBlockY() >> 4;
        int[] sections = new int[max - min + 1];
        for (int i = 0; i < sections.length; i++) sections[i] = min + i;
        return sections;
    }

    @Override public void save(int x, int z) {
        try { level.getClass().getMethod("saveChunk", int.class, int.class).invoke(level, x, z); }
        catch (ReflectiveOperationException ignored) { }
    }

    @Override public void unload(int x, int z, boolean safe) {
        try { level.getClass().getMethod("unloadChunk", int.class, int.class, boolean.class).invoke(level, x, z, safe); }
        catch (ReflectiveOperationException ignored) { }
    }

    @Override public long[] stored() {
        java.util.Map<Long, ? extends cn.nukkit.level.format.FullChunk> loaded =
                level.getProvider().getLoadedChunks();
        long[] result = new long[loaded.size()];
        int index = 0;
        for (cn.nukkit.level.format.FullChunk chunk : loaded.values()) {
            result[index++] = com.fastasyncworldedit.pnx.WorldScan.pack(chunk.getX(), chunk.getZ());
        }
        return result;
    }
}
