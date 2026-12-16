package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockUnknown;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.Chunk;
import cn.nukkit.level.format.ChunkSection;
import cn.nukkit.level.format.generic.BaseFullChunk;
import cn.nukkit.level.format.leveldb.structure.BlockStateSnapshot;
import cn.nukkit.level.format.leveldb.structure.LevelDBChunkSection;
import cn.nukkit.level.format.leveldb.structure.StateBlockStorage;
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

        // A state the server does not know keeps its original name only in the chunk palette: Nukkit replaces it with
        // INFO_UPDATE when the chunk loads, so the raw ID below cannot reveal it. Check the palette first.
        BlockStateSnapshot unsupported = unsupportedState(chunk, x, y, z, layer);
        if (unsupported != null) {
            return NukkitMotBlk.unsupported(level.getBlock(x, y, z, layer, false), unsupported.getVanillaState());
        }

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

    /**
     * Snapshot del estado guardado en la paleta del chunk si el servidor no lo conoce. Null si es un estado normal
     * o si el chunk no usa paleta LevelDB (los mundos Java no guardan estados personalizados).
     */
    private static BlockStateSnapshot unsupportedState(BaseFullChunk chunk, int x, int y, int z, int layer) {
        BlockStateSnapshot state = paletteState(chunk, x, y, z, layer);
        return state != null && state.isCustom() ? state : null;
    }

    /** Estado de la paleta LevelDB en esa posición, sea conocido o no. Null si el chunk no usa paleta. */
    private static BlockStateSnapshot paletteState(BaseFullChunk chunk, int x, int y, int z, int layer) {
        if (!(chunk instanceof Chunk full)) return null;
        // Same section lookup as getFullBlock: section index y >> 4, section-local y & 0x0f.
        ChunkSection section = full.getSection(y >> 4);
        if (!(section instanceof LevelDBChunkSection leveldb)) return null;
        StateBlockStorage[] storages = leveldb.getStorages();
        if (storages == null || layer < 0 || layer >= storages.length || storages[layer] == null) return null;
        return storages[layer].getBlockState(x & 0x0f, y & 0x0f, z & 0x0f);
    }

    @Override public String debugBlock(int x, int y, int z, int layer) {
        if (!inYRange(y) || layer < 0 || layer > maxBlockLayer()) return "posición fuera de rango";
        BaseFullChunk chunk = level.getChunk(x >> 4, z >> 4, false);
        if (chunk == null) return "chunk no cargado";
        StringBuilder out = new StringBuilder();
        try {
            int fullId = chunk.getFullBlock(x & 0x0f, y, z & 0x0f, layer);
            out.append("id crudo=").append(fullId >> Block.DATA_BITS)
                    .append(" meta=").append(fullId & Block.DATA_MASK);
        } catch (RuntimeException e) {
            out.append("id crudo: error ").append(e);
        }
        Block nativeBlock = level.getBlock(x, y, z, layer, false);
        out.append("\nnativo=").append(nativeBlock == null ? "null"
                : nativeBlock.getClass().getSimpleName() + " id=" + nativeBlock.getId() + " meta=" + nativeBlock.getDamage());
        BlockStateSnapshot state = paletteState(chunk, x, y, z, layer);
        if (state == null) {
            out.append("\npaleta: no disponible");
        } else {
            out.append("\npaleta: custom=").append(state.isCustom())
                    .append(" runtimeId=").append(state.getRuntimeId())
                    .append("\nnombre guardado=").append(state.getVanillaState());
        }
        return out.toString();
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
