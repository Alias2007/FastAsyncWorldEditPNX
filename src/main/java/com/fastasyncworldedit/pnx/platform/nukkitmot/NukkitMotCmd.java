package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import com.fastasyncworldedit.pnx.platform.Cmd;

final class NukkitMotCmd extends Command {
    private final Cmd delegate;
    NukkitMotCmd(Cmd delegate) {
        this(delegate, delegate.name());
    }

    NukkitMotCmd(Cmd delegate, String registeredName) {
        super(registeredName, delegate.description(), delegate.usage());
        this.delegate = delegate;
    }
    @Override public boolean execute(CommandSender sender, String label, String[] args) {
        return delegate.run(new NukkitMotActor(sender), label, args);
    }
}
