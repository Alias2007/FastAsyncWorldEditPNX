package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.*;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Selección por jugador (pos1 / pos2). Se guarda por nombre de jugador.
 */
public final class Selections {

    private static final Map<String, Point> POS1 = new ConcurrentHashMap<>();
    private static final Map<String, Point> POS2 = new ConcurrentHashMap<>();

    private Selections() {
    }

    public record Point(World level, int x, int y, int z) {
    }

    /**
     * Caja alineada a los ejes, con mínimos y máximos inclusivos.
     */
    public record Region(World level, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

        static Region of(Point a, Point b) {
            return new Region(
                    a.level(),
                    Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()),
                    Math.max(a.x(), b.x()), Math.max(a.y(), b.y()), Math.max(a.z(), b.z())
            );
        }

        public long volume() {
            return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        }
    }

    public static void setPos1(String player, Point point) {
        POS1.put(player, point);
    }

    public static void setPos2(String player, Point point) {
        POS2.put(player, point);
    }

    public static Optional<Point> getPos1(String player) {
        return Optional.ofNullable(POS1.get(player));
    }

    public static Optional<Point> getPos2(String player) {
        return Optional.ofNullable(POS2.get(player));
    }

    /**
     * @return la región si ambas posiciones existen y están en el mismo nivel.
     */
    public static Optional<Region> region(String player) {
        Point a = POS1.get(player);
        Point b = POS2.get(player);
        if (a == null || b == null || !a.level().sameWorld(b.level())) {
            return Optional.empty();
        }
        return Optional.of(Region.of(a, b));
    }

    public static void clear(String player) {
        POS1.remove(player);
        POS2.remove(player);
    }

    /** Guarda la región como pos1 (esquina mínima) y pos2 (esquina máxima). */
    public static void setRegion(String player, Region region) {
        POS1.put(player, new Point(region.level(), region.minX(), region.minY(), region.minZ()));
        POS2.put(player, new Point(region.level(), region.maxX(), region.maxY(), region.maxZ()));
    }

    /** Agranda la región n bloques hacia la dirección indicada. */
    public static Region expand(Region r, Direction d, int n) {
        return new Region(r.level(),
                r.minX() + (d.dx < 0 ? -n : 0), r.minY() + (d.dy < 0 ? -n : 0), r.minZ() + (d.dz < 0 ? -n : 0),
                r.maxX() + (d.dx > 0 ? n : 0), r.maxY() + (d.dy > 0 ? n : 0), r.maxZ() + (d.dz > 0 ? n : 0));
    }

    /**
     * Reduce la región n bloques desde el lado indicado.
     *
     * @throws IllegalArgumentException si la región queda vacía
     */
    public static Region contract(Region r, Direction d, int n) {
        Region out = new Region(r.level(),
                r.minX() + (d.dx < 0 ? n : 0), r.minY() + (d.dy < 0 ? n : 0), r.minZ() + (d.dz < 0 ? n : 0),
                r.maxX() - (d.dx > 0 ? n : 0), r.maxY() - (d.dy > 0 ? n : 0), r.maxZ() - (d.dz > 0 ? n : 0));
        if (out.minX() > out.maxX() || out.minY() > out.maxY() || out.minZ() > out.maxZ()) {
            throw new IllegalArgumentException("La selección quedaría vacía al reducirla " + n + " bloques.");
        }
        return out;
    }

    /** Mueve la selección n bloques (no mueve bloques). */
    public static Region shift(Region r, Direction d, int n) {
        return new Region(r.level(),
                r.minX() + d.dx * n, r.minY() + d.dy * n, r.minZ() + d.dz * n,
                r.maxX() + d.dx * n, r.maxY() + d.dy * n, r.maxZ() + d.dz * n);
    }
}
