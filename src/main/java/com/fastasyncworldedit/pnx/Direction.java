package com.fastasyncworldedit.pnx;

import java.util.Locale;

/** Direcciones cardinales y verticales para //move y //stack. Acepta nombres en español e inglés. */
public enum Direction {
    NORTH(0, 0, -1, "norte"),
    SOUTH(0, 0, 1, "sur"),
    EAST(1, 0, 0, "este"),
    WEST(-1, 0, 0, "oeste"),
    UP(0, 1, 0, "arriba"),
    DOWN(0, -1, 0, "abajo");

    public final int dx;
    public final int dy;
    public final int dz;
    public final String label;

    Direction(int dx, int dy, int dz, String label) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.label = label;
    }

    /** @return la dirección, o null si no existe. */
    public static Direction parse(String input) {
        return switch (input.toLowerCase(Locale.ROOT)) {
            case "n", "norte", "north" -> NORTH;
            case "s", "sur", "south" -> SOUTH;
            case "e", "este", "east" -> EAST;
            case "w", "o", "oeste", "west" -> WEST;
            case "u", "arriba", "up" -> UP;
            case "d", "abajo", "down" -> DOWN;
            default -> null;
        };
    }
}
