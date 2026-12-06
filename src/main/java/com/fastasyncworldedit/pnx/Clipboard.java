package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.Selections.Region;
import org.powernukkitx.block.Block;
import org.powernukkitx.level.Level;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Portapapeles por jugador. Guarda los bloques de la región relativos a la posición del jugador
 * en el momento de copiar, así //paste los coloca en la posición donde estés.
 */
public final class Clipboard {

    private static final Map<String, Clip> CLIPS = new ConcurrentHashMap<>();

    private Clipboard() {
    }

    /**
     * @param sizeX,sizeY,sizeZ tamaño de la región
     * @param offX,offY,offZ    esquina mínima relativa a la posición del jugador al copiar
     * @param blocks            bloques en orden x, y, z; index = (x * sizeY + y) * sizeZ + z
     */
    public record Clip(int sizeX, int sizeY, int sizeZ, int offX, int offY, int offZ, Block[] blocks) {

        public long volume() {
            return (long) sizeX * sizeY * sizeZ;
        }
    }

    public static Clip copy(Region region, int playerX, int playerY, int playerZ) {
        int sx = region.maxX() - region.minX() + 1;
        int sy = region.maxY() - region.minY() + 1;
        int sz = region.maxZ() - region.minZ() + 1;
        Block[] blocks = new Block[sx * sy * sz];
        Level level = region.level();
        // Un solo objeto por tipo de bloque (runtime id): una región de millones de celdas usa pocos objetos.
        Map<Integer, Block> byRuntimeId = new HashMap<>();
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    Block b = level.getBlock(region.minX() + x, region.minY() + y, region.minZ() + z);
                    blocks[(x * sy + y) * sz + z] = b == null ? null
                            : byRuntimeId.computeIfAbsent(b.getRuntimeId(), key -> b.clone());
                }
            }
        }
        return new Clip(sx, sy, sz,
                region.minX() - playerX, region.minY() - playerY, region.minZ() - playerZ, blocks);
    }

    public static void set(String player, Clip clip) {
        CLIPS.put(player, clip);
    }

    public static Optional<Clip> get(String player) {
        return Optional.ofNullable(CLIPS.get(player));
    }

    /**
     * Pega el portapapeles en el nivel indicado, con la esquina mínima en (px+offX, py+offY, pz+offZ).
     *
     * @return el {@link RegionEditor.Edit} de la operación, para poder deshacerla
     */
    public static RegionEditor.Edit paste(Clip clip, Level level, int px, int py, int pz) {
        if (clip.volume() > RegionEditor.MAX_VOLUME) {
            throw new IllegalArgumentException(
                    "El portapapeles tiene " + clip.volume() + " bloques; el máximo es " + RegionEditor.MAX_VOLUME + ".");
        }
        ChangeLog log = new ChangeLog();
        for (int x = 0; x < clip.sizeX(); x++) {
            for (int y = 0; y < clip.sizeY(); y++) {
                for (int z = 0; z < clip.sizeZ(); z++) {
                    Block b = clip.blocks()[(x * clip.sizeY() + y) * clip.sizeZ() + z];
                    if (b == null) {
                        continue;
                    }
                    RegionEditor.Change c = RegionEditor.placeAt(level,
                            px + clip.offX() + x, py + clip.offY() + y, pz + clip.offZ() + z, b);
                    if (c != null) {
                        log.add(c);
                    }
                }
            }
        }
        return new RegionEditor.Edit(level, clip.volume(), log);
    }

    /** Borra el portapapeles del jugador. */
    public static void clear(String player) {
        CLIPS.remove(player);
    }

    /**
     * Gira el portapapeles alrededor del eje vertical. Cada cuarto de vuelta en sentido horario
     * deja (x, z) en (sizeZ - 1 - z, x). Las esquinas de desplazamiento se conservan.
     *
     * @param quarterTurns número de cuartos de vuelta (1 = 90°, 2 = 180°, 3 = 270°)
     */
    public static Clip rotateY(Clip clip, int quarterTurns) {
        Clip current = clip;
        int turns = ((quarterTurns % 4) + 4) % 4;
        for (int i = 0; i < turns; i++) {
            current = rotateOnce(current);
        }
        return current;
    }

    private static Clip rotateOnce(Clip c) {
        int sx = c.sizeX();
        int sy = c.sizeY();
        int sz = c.sizeZ();
        Block[] out = new Block[sx * sy * sz];
        // El nuevo tamaño es (sz, sy, sx).
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    int nx = sz - 1 - z;
                    int nz = x;
                    out[(nx * sy + y) * sx + nz] = c.blocks()[(x * sy + y) * sz + z];
                }
            }
        }
        return new Clip(sz, sy, sx, c.offX(), c.offY(), c.offZ(), out);
    }

    /**
     * Voltea el portapapeles a lo largo de un eje (x, y o z) y devuelve uno nuevo.
     *
     * @throws IllegalArgumentException si el eje no es x, y o z
     */
    public static Clip flip(Clip clip, char axis) {
        int sx = clip.sizeX();
        int sy = clip.sizeY();
        int sz = clip.sizeZ();
        Block[] out = new Block[sx * sy * sz];
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    int nx = axis == 'x' ? sx - 1 - x : x;
                    int ny = axis == 'y' ? sy - 1 - y : y;
                    int nz = axis == 'z' ? sz - 1 - z : z;
                    out[(nx * sy + ny) * sz + nz] = clip.blocks()[(x * sy + y) * sz + z];
                }
            }
        }
        if (axis != 'x' && axis != 'y' && axis != 'z') {
            throw new IllegalArgumentException("El eje debe ser x, y o z.");
        }
        return new Clip(sx, sy, sz, clip.offX(), clip.offY(), clip.offZ(), out);
    }
}
