package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.WorldScan;
import com.fastasyncworldedit.pnx.platform.ChunkStore;
import org.powernukkitx.level.format.ChunkSection;
import org.powernukkitx.level.format.IChunk;
import org.powernukkitx.level.format.LevelProvider;

import java.util.Arrays;

/** Chunks de un mundo de PNX, a través de su proveedor. */
final class PnxChunks implements ChunkStore {

    private final LevelProvider provider;

    PnxChunks(LevelProvider provider) {
        this.provider = provider;
    }

    @Override
    public boolean load(int chunkX, int chunkZ) {
        return provider.loadChunk(chunkX, chunkZ, false);
    }

    @Override
    public boolean isLoaded(int chunkX, int chunkZ) {
        return provider.isChunkLoaded(chunkX, chunkZ);
    }

    @Override
    public int[] nonEmptySections(int chunkX, int chunkZ) {
        IChunk chunk = provider.getLoadedChunk(chunkX, chunkZ);
        if (chunk == null) {
            return null;
        }
        int[] out = new int[chunk.getSections().length];
        int n = 0;
        for (ChunkSection section : chunk.getSections()) {
            if (section != null && !section.isEmpty()) {
                out[n++] = section.y();
            }
        }
        return Arrays.copyOf(out, n);
    }

    @Override
    public void save(int chunkX, int chunkZ) {
        provider.saveChunk(chunkX, chunkZ);
    }

    @Override
    public void unload(int chunkX, int chunkZ, boolean safe) {
        provider.unloadChunk(chunkX, chunkZ, safe);
    }

    /**
     * Lee las claves de LevelDB del proveedor (por reflexión: la librería no está en el classpath de compilación).
     */
    @Override
    public long[] stored() throws Exception {
        Object storage = provider.getClass().getMethod("getStorage").invoke(provider);
        Object db = storage.getClass().getMethod("getDb").invoke(storage);
        Class<?> dbClass = Class.forName("org.iq80.leveldb.DB");
        Class<?> iterClass = Class.forName("org.iq80.leveldb.DBIterator");
        Object it = dbClass.getMethod("iterator").invoke(db);
        java.lang.reflect.Method seekToFirst = iterClass.getMethod("seekToFirst");
        java.lang.reflect.Method hasNext = iterClass.getMethod("hasNext");
        java.lang.reflect.Method peekNext = iterClass.getMethod("peekNext");
        java.lang.reflect.Method next = iterClass.getMethod("next");
        java.lang.reflect.Method close = iterClass.getMethod("close");
        long[] found = new long[1024];
        int n = 0;
        try {
            seekToFirst.invoke(it);
            while ((Boolean) hasNext.invoke(it)) {
                java.util.Map.Entry<?, ?> entry = (java.util.Map.Entry<?, ?>) peekNext.invoke(it);
                byte[] key = (byte[]) entry.getKey();
                next.invoke(it);
                long packed = WorldScan.decodeVersionKey(key);
                if (packed == -1L) {
                    continue;
                }
                if (n == found.length) {
                    found = Arrays.copyOf(found, n * 2);
                }
                found[n++] = packed;
            }
        } finally {
            close.invoke(it);
        }
        return Arrays.copyOf(found, n);
    }
}
