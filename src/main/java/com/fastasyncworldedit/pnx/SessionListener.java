package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.PlayerRef;

/**
 * Al salir del servidor libera la selección, el portapapeles, el historial y la simetría del jugador.
 * Sin esto, esos mapas por nombre crecen sin límite con cada jugador que entra.
 */
public final class SessionListener {

    private SessionListener() {
    }

    public static void quit(PlayerRef player) {
        String name = player.name();
        BatchJobs.stopNow(name);
        Selections.clear(name);
        Clipboard.clear(name);
        History.clear(name);
        Symmetry.clear(name);
    }
}
