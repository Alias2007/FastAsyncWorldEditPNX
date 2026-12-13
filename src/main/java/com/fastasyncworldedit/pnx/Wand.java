package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.Interact;
import com.fastasyncworldedit.pnx.platform.PlayerRef;

/**
 * La hacha de selección (//wand). Se identifica por su id y su nombre personalizado.
 */
public final class Wand {

    public static final String ITEM_ID = "minecraft:wooden_axe";
    public static final String NAME = "§6Hacha FAWE";

    private Wand() {
    }

    /** Le da al jugador la hacha de selección. Devuelve false si no entró en el inventario. */
    public static boolean give(PlayerRef player) {
        return player.give(ITEM_ID, NAME);
    }

    /** True si el ítem en la mano del clic es la hacha de selección. */
    public static boolean isWand(Interact event) {
        return ITEM_ID.equals(event.itemId()) && NAME.equals(event.itemName());
    }
}
