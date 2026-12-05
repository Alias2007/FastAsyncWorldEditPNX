package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.Selections.Region;
import org.powernukkitx.block.Block;
import org.powernukkitx.block.BlockUnknown;
import org.powernukkitx.level.Level;
import org.powernukkitx.registry.Registries;

/**
 * Operaciones sobre regiones: rellenar y reparar bloques con ids no válidos.
 */
public final class RegionEditor {

    /** Límite de bloques por operación para no bloquear el hilo principal. */
    public static final long MAX_VOLUME = 1_000_000L;

    /** Bloque que usa //fixblock si no indicas uno. */
    public static final String DEFAULT_FIX_BLOCK = "minecraft:stone";

    private RegionEditor() {
    }

    public record Result(long scanned, long changed) {
    }

    /**
     * Resuelve un id de bloque (con o sin "minecraft:") solo si está registrado.
     *
     * @return el bloque, o null si el id no existe en el registro de PNX
     */
    public static Block resolve(String input) {
        String id = input.contains(":") ? input : "minecraft:" + input;
        String canonical = Registries.BLOCK.findRegisteredIdentifier(id);
        if (canonical == null) {
            return null;
        }
        return Block.get(canonical);
    }

    public static Result fill(Region region, Block template) {
        checkVolume(region);
        Level level = region.level();
        long changed = 0;
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    if (place(level, x, y, z, template)) {
                        changed++;
                    }
                }
            }
        }
        return new Result(region.volume(), changed);
    }

    /**
     * Reemplaza los bloques cuyo id no está registrado en PNX, o que se leen como BlockUnknown
     * o lanzan excepción al leerlos.
     */
    public static Result fixBroken(Region region, Block replacement) {
        checkVolume(region);
        Level level = region.level();
        long changed = 0;
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    if (isBroken(level, x, y, z) && place(level, x, y, z, replacement)) {
                        changed++;
                    }
                }
            }
        }
        return new Result(region.volume(), changed);
    }

    private static boolean isBroken(Level level, int x, int y, int z) {
        try {
            Block block = level.getBlock(x, y, z);
            if (block == null || block instanceof BlockUnknown) {
                return true;
            }
            return Registries.BLOCK.findRegisteredIdentifier(block.getId()) == null;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static boolean place(Level level, int x, int y, int z, Block template) {
        try {
            return level.setBlock(x, y, z, template.clone(), true, false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void checkVolume(Region region) {
        if (region.volume() > MAX_VOLUME) {
            throw new IllegalArgumentException(
                    "La selección tiene " + region.volume() + " bloques; el máximo es " + MAX_VOLUME + ".");
        }
    }
}
