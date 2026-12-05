package com.fastasyncworldedit.pnx;

import org.powernukkitx.Player;
import org.powernukkitx.block.Block;
import org.powernukkitx.event.EventHandler;
import org.powernukkitx.event.Listener;
import org.powernukkitx.event.player.PlayerInteractEvent;

/**
 * Click izquierdo con la hacha: pos1. Click derecho: pos2. No se coloca ni rompe el bloque.
 */
public final class WandListener implements Listener {

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (!Wand.isWand(event.getItem())) {
            return;
        }
        Block block = event.getBlock();
        if (block == null) {
            return;
        }
        PlayerInteractEvent.Action action = event.getAction();
        if (action != PlayerInteractEvent.Action.LEFT_CLICK_BLOCK
                && action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        event.setCancelled();

        Player player = event.getPlayer();
        Selections.Point point = new Selections.Point(block.getLevel(), block.getFloorX(), block.getFloorY(),
                block.getFloorZ());
        if (action == PlayerInteractEvent.Action.LEFT_CLICK_BLOCK) {
            Selections.setPos1(player.getName(), point);
            player.sendMessage("§a[FAWE] §rPosición 1: " + point.x() + ", " + point.y() + ", " + point.z());
        } else {
            Selections.setPos2(player.getName(), point);
            player.sendMessage("§a[FAWE] §rPosición 2: " + point.x() + ", " + point.y() + ", " + point.z());
        }
    }
}
