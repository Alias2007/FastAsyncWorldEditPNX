package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.Selections.Region;
import com.fastasyncworldedit.pnx.platform.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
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
     * Índices de la paleta por celda. El índice 0 de la paleta es una celda vacía. El ancho se elige según el
     * tamaño de la paleta: 1 byte hasta 256 entradas, 2 bytes hasta 65 536, y 4 bytes a partir de ahí.
     * Así un esquema de cientos de millones de celdas gasta 1 o 2 bytes por celda, no una referencia.
     */
    public static final class Cells {
        private final byte[] bytes;
        private final short[] shorts;
        private final int[] ints;

        private Cells(byte[] bytes, short[] shorts, int[] ints) {
            this.bytes = bytes;
            this.shorts = shorts;
            this.ints = ints;
        }

        static Cells of(int count, int paletteSize) {
            if (paletteSize <= 256) {
                return new Cells(new byte[count], null, null);
            }
            if (paletteSize <= 65536) {
                return new Cells(null, new short[count], null);
            }
            return new Cells(null, null, new int[count]);
        }

        int get(int i) {
            if (bytes != null) {
                return bytes[i] & 0xff;
            }
            if (shorts != null) {
                return shorts[i] & 0xffff;
            }
            return ints[i];
        }

        void set(int i, int value) {
            if (bytes != null) {
                bytes[i] = (byte) value;
            } else if (shorts != null) {
                shorts[i] = (short) value;
            } else {
                ints[i] = value;
            }
        }
    }

    /**
     * @param sizeX,sizeY,sizeZ tamaño de la región
     * @param offX,offY,offZ    esquina mínima relativa a la posición del jugador al copiar
     * @param palette           bloques distintos; la entrada 0 es null (celda vacía)
     * @param cells             índice en la paleta de cada celda; index = (x * sizeY + y) * sizeZ + z
     */
    public record Clip(int sizeX, int sizeY, int sizeZ, int offX, int offY, int offZ, Blk[] palette, Cells cells) {

        public long volume() {
            return (long) sizeX * sizeY * sizeZ;
        }

        /** Bloque de la celda con índice lineal (x * sizeY + y) * sizeZ + z, o null si está vacía. */
        public Blk blockAt(int index) {
            return palette[cells.get(index)];
        }

        /**
         * Crea un portapapeles desde un arreglo de bloques. Los bloques que son el mismo objeto comparten entrada
         * en la paleta. Usa memoria temporal de un int por celda: para esquemas grandes usar los cargadores.
         */
        public static Clip of(int sizeX, int sizeY, int sizeZ, int offX, int offY, int offZ, Blk[] blocks) {
            Map<Blk, Integer> ids = new IdentityHashMap<>();
            List<Blk> palette = new ArrayList<>();
            palette.add(null);
            int[] indices = new int[blocks.length];
            for (int i = 0; i < blocks.length; i++) {
                Blk b = blocks[i];
                if (b != null) {
                    Integer id = ids.get(b);
                    if (id == null) {
                        id = palette.size();
                        palette.add(b);
                        ids.put(b, id);
                    }
                    indices[i] = id;
                }
            }
            return Clipboard.build(sizeX, sizeY, sizeZ, offX, offY, offZ, palette, indices);
        }
    }

    /** Arma un portapapeles desde una paleta (entrada 0 = null) y un índice de paleta por celda. */
    static Clip build(int sx, int sy, int sz, int offX, int offY, int offZ, List<Blk> palette, int[] indices) {
        Cells cells = Cells.of(indices.length, palette.size());
        for (int i = 0; i < indices.length; i++) {
            cells.set(i, indices[i]);
        }
        return new Clip(sx, sy, sz, offX, offY, offZ, palette.toArray(new Blk[0]), cells);
    }

    public static Clip copy(Region region, int playerX, int playerY, int playerZ) {
        int sx = region.maxX() - region.minX() + 1;
        int sy = region.maxY() - region.minY() + 1;
        int sz = region.maxZ() - region.minZ() + 1;
        // Los índices del portapapeles son int: COPY_MAX_VOLUME tiene que quedar por debajo de Integer.MAX_VALUE.
        long volume = (long) sx * sy * sz;
        if (volume > RegionEditor.COPY_MAX_VOLUME) {
            throw new IllegalArgumentException("La selección tiene " + volume + " bloques; el máximo copiable es "
                    + RegionEditor.COPY_MAX_VOLUME + ".");
        }
        World level = region.level();
        int[] indices = new int[(int) volume];
        // Un solo objeto por tipo de bloque (runtime id): la paleta tiene una entrada por tipo.
        List<Blk> palette = new ArrayList<>();
        palette.add(null);
        Map<Long, Integer> byRuntimeId = new HashMap<>();
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    Blk b = level.block(region.minX() + x, region.minY() + y, region.minZ() + z);
                    if (b == null) {
                        continue;
                    }
                    Integer id = byRuntimeId.get(b.runtimeKey());
                    if (id == null) {
                        id = palette.size();
                        palette.add(b);
                        byRuntimeId.put(b.runtimeKey(), id);
                    }
                    indices[(x * sy + y) * sz + z] = id;
                }
            }
        }
        return build(sx, sy, sz, region.minX() - playerX, region.minY() - playerY, region.minZ() - playerZ,
                palette, indices);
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
    public static RegionEditor.Edit paste(Clip clip, World level, int px, int py, int pz) {
        if (clip.volume() > RegionEditor.MAX_VOLUME) {
            throw new IllegalArgumentException(
                    "El portapapeles tiene " + clip.volume() + " bloques; el máximo es " + RegionEditor.MAX_VOLUME + ".");
        }
        ChangeLog log = new ChangeLog();
        long[] failed = new long[1];
        int baseX = px + clip.offX();
        int baseY = py + clip.offY();
        int baseZ = pz + clip.offZ();
        int lastCx = Integer.MIN_VALUE;
        int lastCz = Integer.MIN_VALUE;
        for (int x = 0; x < clip.sizeX(); x++) {
            for (int y = 0; y < clip.sizeY(); y++) {
                for (int z = 0; z < clip.sizeZ(); z++) {
                    Blk b = clip.blockAt((x * clip.sizeY() + y) * clip.sizeZ() + z);
                    if (b == null || !b.placeable()) {
                        if (b != null) failed[0]++;
                        continue;
                    }
                    int wx = baseX + x;
                    int wz = baseZ + z;
                    if ((wx >> 4) != lastCx || (wz >> 4) != lastCz) {
                        lastCx = wx >> 4;
                        lastCz = wz >> 4;
                        RegionEditor.prepareChunk(level, lastCx, lastCz);
                    }
                    RegionEditor.Change c = RegionEditor.placeAt(level, wx, baseY + y, wz, b, failed);
                    if (c != null) {
                        log.add(c);
                    }
                }
            }
        }
        return new RegionEditor.Edit(level, clip.volume(), log, failed[0]);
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
        // El nuevo tamaño es (sz, sy, sx). La paleta se comparte: solo cambian las posiciones.
        Cells out = Cells.of(sx * sy * sz, c.palette().length);
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    int nx = sz - 1 - z;
                    int nz = x;
                    out.set((nx * sy + y) * sx + nz, c.cells().get((x * sy + y) * sz + z));
                }
            }
        }
        return new Clip(sz, sy, sx, c.offX(), c.offY(), c.offZ(), c.palette(), out);
    }

    /**
     * Voltea el portapapeles a lo largo de un eje (x, y o z) y devuelve uno nuevo.
     *
     * @throws IllegalArgumentException si el eje no es x, y o z
     */
    public static Clip flip(Clip clip, char axis) {
        if (axis != 'x' && axis != 'y' && axis != 'z') {
            throw new IllegalArgumentException("El eje debe ser x, y o z.");
        }
        int sx = clip.sizeX();
        int sy = clip.sizeY();
        int sz = clip.sizeZ();
        Cells out = Cells.of(sx * sy * sz, clip.palette().length);
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    int nx = axis == 'x' ? sx - 1 - x : x;
                    int ny = axis == 'y' ? sy - 1 - y : y;
                    int nz = axis == 'z' ? sz - 1 - z : z;
                    out.set((nx * sy + ny) * sz + nz, clip.cells().get((x * sy + y) * sz + z));
                }
            }
        }
        return new Clip(sx, sy, sz, clip.offX(), clip.offY(), clip.offZ(), clip.palette(), out);
    }
}
