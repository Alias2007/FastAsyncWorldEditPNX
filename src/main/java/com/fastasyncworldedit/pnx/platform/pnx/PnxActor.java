package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.platform.Actor;
import com.fastasyncworldedit.pnx.platform.PlayerRef;
import org.powernukkitx.command.CommandSender;

/** Quien ejecuta un comando de PNX: un jugador o la consola. */
final class PnxActor implements Actor {

    private final CommandSender sender;

    PnxActor(CommandSender sender) {
        this.sender = sender;
    }

    @Override
    public String name() {
        return sender.getName();
    }

    @Override
    public void send(String message) {
        sender.sendMessage(message);
    }

    @Override
    public PlayerRef player() {
        return sender.isPlayer() ? new PnxPlayer(sender.asPlayer()) : null;
    }
}
