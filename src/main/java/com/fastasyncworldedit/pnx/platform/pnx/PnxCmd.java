package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.platform.Cmd;
import org.powernukkitx.command.Command;
import org.powernukkitx.command.CommandSender;

/** Registra un comando del núcleo en PNX. */
final class PnxCmd extends Command {

    private final Cmd cmd;

    PnxCmd(Cmd cmd) {
        super(cmd.name(), cmd.description(), cmd.usage());
        this.cmd = cmd;
    }

    @Override
    public boolean execute(CommandSender sender, String commandLabel, String[] args) {
        return cmd.run(new PnxActor(sender), commandLabel, args);
    }
}
