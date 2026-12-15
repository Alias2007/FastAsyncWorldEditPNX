package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import com.fastasyncworldedit.pnx.platform.Actor;
import com.fastasyncworldedit.pnx.platform.PlayerRef;

final class NukkitMotActor implements Actor {
    private final CommandSender sender;
    NukkitMotActor(CommandSender sender) { this.sender = sender; }
    @Override public String name() { return sender.getName(); }
    @Override public void send(String message) { sender.sendMessage(message); }
    @Override public PlayerRef player() {
        return sender instanceof Player player ? new NukkitMotPlayer(player) : null;
    }
}
