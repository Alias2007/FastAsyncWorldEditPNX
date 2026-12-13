package com.fastasyncworldedit.pnx.platform;

/** Un jugador conectado. */
public interface PlayerRef extends Actor {

    World world();

    /** Bloque bajo los pies, redondeado hacia abajo. */
    int blockX();

    int blockY();

    int blockZ();

    /** Teletransporta al jugador a (x, y, z) del mundo. */
    boolean teleport(World world, int x, int y, int z);

    /** Pone un ítem en el inventario del jugador: id canónico y nombre personalizado. Devuelve false si no entró. */
    boolean give(String itemId, String customName);

    /** Permite volar y, si flying es true, pone al jugador a volar ya. */
    void setFlight(boolean allow, boolean flying);

    /** Líneas con los datos del ítem de la mano (id, metadatos, nombre). Vacío si la mano está vacía. */
    String[] heldItemLines();
}
