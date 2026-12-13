package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.Actor;
import com.fastasyncworldedit.pnx.platform.Cmd;

/**
 * Base de los comandos del plugin. Guarda nombre, descripción y uso, y delega la ejecución en {@link #execute}.
 * No depende de ningún servidor: cada adaptador lo registra mediante {@link Cmd}.
 */
public abstract class CommandBase implements Cmd {

    private final String name;
    private final String description;
    private final String usage;

    protected CommandBase(String name, String description, String usage) {
        this.name = name;
        this.description = description;
        this.usage = usage;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public String usage() {
        return usage;
    }

    @Override
    public boolean run(Actor sender, String label, String[] args) {
        return execute(sender, label, args);
    }

    /** Ejecuta el comando. Devuelve true si el comando se atendió. */
    public abstract boolean execute(Actor sender, String commandLabel, String[] args);
}
