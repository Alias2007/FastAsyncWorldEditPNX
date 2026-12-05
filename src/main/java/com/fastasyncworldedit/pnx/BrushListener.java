package com.fastasyncworldedit.pnx;

import org.powernukkitx.Player;
import org.powernukkitx.block.Block;
import org.powernukkitx.event.EventHandler;
import org.powernukkitx.event.Listener;
import org.powernukkitx.event.player.PlayerInteractEvent;
import org.powernukkitx.math.BlockFace;

import java.util.Optional;

/**
 * Clic derecho con la brocha: aplica la forma sobre la cara del bloque en la que haces clic.
 * El clic se cancela para no colocar ni romper bloques por otro lado.
 */
public final class BrushListener implements Listener {

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (!Brush.isTool(event.getItem())) {
            return;
        }
        if (event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) {
            event.setCancelled();
            return;
        }
        event.setCancelled();

        Block clicked = event.getBlock();
        Player player = event.getPlayer();
        if (clicked == null) {
            return;
        }
        Optional<Brush.Settings> settings = Brush.getSettings(player.getName());
        if (settings.isEmpty()) {
            player.sendMessage("§c[FAWE] §rConfigura la brocha primero: //brush <bloque> [radio] [forma]");
            return;
        }
        Block template = RegionEditor.resolve(settings.get().blockId());
        if (template == null) {
            player.sendMessage("§c[FAWE] §rEl bloque de la brocha ya no existe en PNX: "
                    + settings.get().blockId());
            return;
        }

        // Centra la brocha justo fuera de la cara clicada.
        BlockFace face = event.getFace();
        int ox = face == null ? 0 : face.getXOffset();
        int oy = face == null ? 0 : face.getYOffset();
        int oz = face == null ? 0 : face.getZOffset();
        int cx = clicked.getFloorX() + ox;
        int cy = clicked.getFloorY() + oy;
        int cz = clicked.getFloorZ() + oz;

        try {
            RegionEditor.Edit edit = Brush.apply(clicked.getLevel(), cx, cy, cz, settings.get(), template);
            History.push(player.getName(), edit);
            player.sendMessage("§a[FAWE] §r" + edit.changed() + " bloques con la brocha");
        } catch (RuntimeException e) {
            player.sendMessage("§c[FAWE] §r" + e.getMessage());
        }
    }
}
