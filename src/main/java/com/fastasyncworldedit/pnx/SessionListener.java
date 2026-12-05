package com.fastasyncworldedit.pnx;

import org.powernukkitx.Player;
import org.powernukkitx.event.EventHandler;
import org.powernukkitx.event.Listener;
import org.powernukkitx.event.player.PlayerQuitEvent;

/**
 * Al salir del servidor libera la selección, el portapapeles, el historial y la simetría del jugador.
 * Sin esto, esos mapas por nombre crecen sin límite con cada jugador que entra.
 */
public final class SessionListener implements Listener {

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        String name = player.getName();
        BatchJobs.stopNow(name);
        Selections.clear(name);
        Clipboard.clear(name);
        History.clear(name);
        Symmetry.clear(name);
    }
}
