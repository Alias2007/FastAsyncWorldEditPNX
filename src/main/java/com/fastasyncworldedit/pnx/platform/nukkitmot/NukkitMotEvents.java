package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.block.Block;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.item.Item;
import cn.nukkit.math.BlockFace;
import com.fastasyncworldedit.pnx.FaweCore;
import com.fastasyncworldedit.pnx.platform.Interact;

final class NukkitMotEvents implements Listener {
    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getBlock();
        if (block == null) return;
        Interact.Action action = switch (event.getAction()) {
            case LEFT_CLICK_BLOCK -> Interact.Action.LEFT_CLICK_BLOCK;
            case RIGHT_CLICK_BLOCK -> Interact.Action.RIGHT_CLICK_BLOCK;
            default -> Interact.Action.OTHER;
        };
        Item item = event.getItem();
        String itemId = item == null || item.isNull() ? null : "minecraft:" + NukkitMotBlocks.itemName(item.getId());
        String itemName = item == null || item.isNull() || !item.hasCustomName() ? null : item.getCustomName();
        BlockFace face = event.getFace();
        int[] offset = face == null ? null : new int[]{face.getXOffset(), face.getYOffset(), face.getZOffset()};
        Interact interact = new Interact(new NukkitMotPlayer(event.getPlayer()),
                new NukkitMotWorld(event.getPlayer().getLevel()), block.getFloorX(), block.getFloorY(),
                block.getFloorZ(), action, itemId, itemName, offset);
        FaweCore.interact(interact);
        if (interact.cancelled()) event.setCancelled();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() != null) FaweCore.quit(new NukkitMotPlayer(event.getPlayer()));
    }
}
