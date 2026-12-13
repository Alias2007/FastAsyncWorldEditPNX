package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.FaweCore;
import com.fastasyncworldedit.pnx.platform.Interact;
import org.powernukkitx.block.Block;
import org.powernukkitx.event.EventHandler;
import org.powernukkitx.event.Listener;
import org.powernukkitx.event.player.PlayerInteractEvent;
import org.powernukkitx.event.player.PlayerQuitEvent;
import org.powernukkitx.item.Item;
import org.powernukkitx.math.BlockFace;

/** Traduce los eventos de PNX a los del núcleo. */
final class PnxEvents implements Listener {

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getBlock();
        if (block == null) {
            return;
        }
        Interact.Action action = switch (event.getAction()) {
            case LEFT_CLICK_BLOCK -> Interact.Action.LEFT_CLICK_BLOCK;
            case RIGHT_CLICK_BLOCK -> Interact.Action.RIGHT_CLICK_BLOCK;
            default -> Interact.Action.OTHER;
        };
        Item item = event.getItem();
        String itemId = item == null || item.isNull() ? null : item.getId();
        String itemName = item == null || item.isNull() || !item.hasCustomName() ? null : item.getCustomName();
        BlockFace face = event.getFace();
        int[] offset = face == null ? null : new int[]{face.getXOffset(), face.getYOffset(), face.getZOffset()};
        Interact interact = new Interact(new PnxPlayer(event.getPlayer()), new PnxWorld(block.getLevel()),
                block.getFloorX(), block.getFloorY(), block.getFloorZ(), action, itemId, itemName, offset);
        FaweCore.interact(interact);
        if (interact.cancelled()) {
            event.setCancelled();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() != null) {
            FaweCore.quit(new PnxPlayer(event.getPlayer()));
        }
    }
}
