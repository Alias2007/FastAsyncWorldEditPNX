package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.platform.PlayerRef;
import com.fastasyncworldedit.pnx.platform.World;
import org.powernukkitx.Player;
import org.powernukkitx.item.Item;
import org.powernukkitx.level.Position;

import java.util.ArrayList;
import java.util.List;

/** Jugador de PNX. */
final class PnxPlayer implements PlayerRef {

    private final Player player;

    PnxPlayer(Player player) {
        this.player = player;
    }

    @Override
    public String name() {
        return player.getName();
    }

    @Override
    public void send(String message) {
        player.sendMessage(message);
    }

    @Override
    public PlayerRef player() {
        return this;
    }

    @Override
    public World world() {
        return new PnxWorld(player.getLevel());
    }

    @Override
    public int blockX() {
        return player.getFloorX();
    }

    @Override
    public int blockY() {
        return player.getFloorY();
    }

    @Override
    public int blockZ() {
        return player.getFloorZ();
    }

    @Override
    public boolean teleport(World world, int x, int y, int z) {
        if (!(world instanceof PnxWorld pnx)) {
            return false;
        }
        return player.teleport(new Position(x + 0.5, y, z + 0.5, pnx.level()));
    }

    @Override
    public boolean give(String itemId, String customName) {
        Item item = Item.get(itemId);
        item.setCustomName(customName);
        return player.getInventory().addItem(item).length == 0;
    }

    @Override
    public void setFlight(boolean allow, boolean flying) {
        player.setAllowFlight(allow);
        player.setFlying(flying);
    }

    @Override
    public String[] heldItemLines() {
        Item hand = player.getInventory().getItemInMainHand();
        if (hand == null || hand.isNull()) {
            return new String[0];
        }
        List<String> lines = new ArrayList<>();
        lines.add("Id: " + hand.getId());
        lines.add("ID numérica (runtime): " + hand.getRuntimeId());
        if (hand.isBlock()) {
            lines.add("Id del bloque: " + hand.getBlockId());
        }
        if (hand.getDamage() != 0) {
            lines.add("Metadato (daño): " + hand.getDamage());
        }
        if (hand.hasCustomName()) {
            lines.add("Nombre personalizado: " + hand.getCustomName());
        }
        return lines.toArray(new String[0]);
    }

    /** Jugador nativo, para el adaptador. */
    Player handle() {
        return player;
    }
}
