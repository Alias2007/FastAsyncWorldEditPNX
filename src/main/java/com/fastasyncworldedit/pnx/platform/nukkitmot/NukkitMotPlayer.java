package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.Player;
import cn.nukkit.item.Item;
import cn.nukkit.level.Position;
import com.fastasyncworldedit.pnx.platform.PlayerRef;
import com.fastasyncworldedit.pnx.platform.World;
import java.util.ArrayList;
import java.util.List;

final class NukkitMotPlayer implements PlayerRef {
    private final Player player;
    NukkitMotPlayer(Player player) { this.player = player; }

    @Override public String name() { return player.getName(); }
    @Override public void send(String message) { player.sendMessage(message); }
    @Override public PlayerRef player() { return this; }
    @Override public World world() { return new NukkitMotWorld(player.getLevel()); }
    @Override public int blockX() { return player.getFloorX(); }
    @Override public int blockY() { return player.getFloorY(); }
    @Override public int blockZ() { return player.getFloorZ(); }

    @Override public boolean teleport(World world, int x, int y, int z) {
        if (!(world instanceof NukkitMotWorld mot)) return false;
        return player.teleport(new Position(x + 0.5, y, z + 0.5, mot.handle()));
    }

    @Override public boolean give(String itemId, String customName) {
        int id = NukkitMotBlocks.itemId(itemId);
        if (id < 0) return false;
        Item item = Item.get(id);
        if (item == null || item.isNull()) return false;
        item.setCustomName(customName);
        return player.getInventory().addItem(item).length == 0;
    }

    @Override public void setFlight(boolean allow, boolean flying) {
        player.setAllowFlight(allow);
        try {
            player.getClass().getMethod("setFlying", boolean.class).invoke(player, flying);
        } catch (ReflectiveOperationException ignored) { }
    }

    @Override public String[] heldItemLines() {
        Item item = player.getInventory().getItemInHand();
        if (item == null || item.isNull()) return new String[0];
        List<String> lines = new ArrayList<>();
        lines.add("Id numérica: " + item.getId());
        if (item.getDamage() != 0) lines.add("Metadato: " + item.getDamage());
        if (item.hasCustomName()) lines.add("Nombre personalizado: " + item.getCustomName());
        return lines.toArray(new String[0]);
    }
}
