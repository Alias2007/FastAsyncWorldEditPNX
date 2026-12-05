package com.fastasyncworldedit.pnx;

import org.powernukkitx.level.Level;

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

    public record Point(Level level, int x, int y, int z) {
    }

    /**
     * Caja alineada a los ejes, con mínimos y máximos inclusivos.
     */
    public record Region(Level level, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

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
        if (a == null || b == null || a.level() != b.level()) {
            return Optional.empty();
        }
        return Optional.of(Region.of(a, b));
    }

    public static void clear(String player) {
        POS1.remove(player);
        POS2.remove(player);
    }
}
