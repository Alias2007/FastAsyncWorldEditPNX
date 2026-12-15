package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.level.Level;
import cn.nukkit.level.format.Chunk;
import cn.nukkit.level.format.ChunkSection;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.format.LevelProvider;
import cn.nukkit.level.format.generic.BaseFullChunk;
import com.fastasyncworldedit.pnx.WorldScan;
import com.fastasyncworldedit.pnx.platform.ChunkStore;

import java.io.File;
import java.io.RandomAccessFile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class NukkitMotChunks implements ChunkStore {
    private static final Pattern REGION_NAME = Pattern.compile("r\\\\.(-?\\\\d+)\\\\.(-?\\\\d+)\\\\.mca");
    private final Level level;
    private final LevelProvider provider;

    NukkitMotChunks(Level level) {
        this.level = level;
        this.provider = level.getProvider();
    }

    @Override public boolean load(int x, int z) {
        return provider.loadChunk(x, z, false);
    }

    @Override public boolean isLoaded(int x, int z) {
        return provider.isChunkLoaded(x, z);
    }

    @Override public int[] nonEmptySections(int x, int z) {
        BaseFullChunk base = provider.getLoadedChunk(x, z);
        if (base == null) return null;
        if (base instanceof Chunk chunk) {
            ChunkSection[] sections = chunk.getSections();
            int[] result = new int[sections.length];
            int count = 0;
            for (ChunkSection section : sections) {
                if (section != null && !section.isEmpty()) {
                    result[count++] = section.getY();
                }
            }
            return Arrays.copyOf(result, count);
        }
        int min = provider.getMinBlockY() >> 4;
        int max = provider.getMaxBlockY() >> 4;
        int[] result = new int[max - min + 1];
        for (int i = 0; i < result.length; i++) result[i] = min + i;
        return result;
    }

    @Override public void save(int x, int z) {
        provider.saveChunk(x, z);
    }

    @Override public void unload(int x, int z, boolean safe) {
        provider.unloadChunk(x, z, safe);
    }

    @Override public long[] stored() throws Exception {
        // Nukkit-MOT LevelDB stores a 9-byte VERSION key for each overworld chunk.
        try {
            Field dbField = provider.getClass().getDeclaredField("db");
            dbField.setAccessible(true);
            Object db = dbField.get(provider);
            Class<?> dbType = Class.forName("org.iq80.leveldb.DB");
            Method iteratorMethod = dbType.getMethod("iterator");
            Object iterator = iteratorMethod.invoke(db);
            Class<?> iteratorType = Class.forName("org.iq80.leveldb.DBIterator");
            Method seekToFirst = iteratorType.getMethod("seekToFirst");
            Method hasNext = iteratorType.getMethod("hasNext");
            Method peekNext = iteratorType.getMethod("peekNext");
            Method next = iteratorType.getMethod("next");
            Method close = iteratorType.getMethod("close");
            ArrayList<Long> found = new ArrayList<>();
            try {
                seekToFirst.invoke(iterator);
                while (Boolean.TRUE.equals(hasNext.invoke(iterator))) {
                    Map.Entry<?, ?> entry = (Map.Entry<?, ?>) peekNext.invoke(iterator);
                    byte[] key = (byte[]) entry.getKey();
                    next.invoke(iterator);
                    long packed = WorldScan.decodeVersionKey(key);
                    if (packed != -1L) found.add(packed);
                }
            } finally {
                close.invoke(iterator);
            }
            long[] result = new long[found.size()];
            for (int i = 0; i < result.length; i++) result[i] = found.get(i);
            return result;
        } catch (NoSuchFieldException | ClassNotFoundException ignored) {
            return storedAnvil();
        }
    }

    private long[] storedAnvil() throws Exception {
        File regionDir = new File(provider.getRegionPath(), "region");
        File[] files = regionDir.listFiles((dir, name) -> REGION_NAME.matcher(name).matches());
        if (files == null || files.length == 0) return new long[0];

        ArrayList<Long> found = new ArrayList<>();
        byte[] header = new byte[4096];
        for (File file : files) {
            Matcher matcher = REGION_NAME.matcher(file.getName());
            if (!matcher.matches()) continue;
            int regionX = Integer.parseInt(matcher.group(1));
            int regionZ = Integer.parseInt(matcher.group(2));
            try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
                if (input.length() < 4096) continue;
                input.readFully(header);
                for (int index = 0; index < 1024; index++) {
                    int offset = ((header[index * 4] & 0xff) << 16)
                            | ((header[index * 4 + 1] & 0xff) << 8)
                            | (header[index * 4 + 2] & 0xff);
                    if (offset == 0) continue;
                    int localX = index & 31;
                    int localZ = index >> 5;
                    found.add(WorldScan.pack(regionX * 32 + localX, regionZ * 32 + localZ));
                }
            }
        }
        long[] result = new long[found.size()];
        for (int i = 0; i < result.length; i++) result[i] = found.get(i);
        return result;
    }
}
