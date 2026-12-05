package com.fastasyncworldedit.pnx;

import org.powernukkitx.plugin.PluginBase;

public class FastAsyncWorldEditPNX extends PluginBase {

    public static FastAsyncWorldEditPNX INSTANCE;

    @Override
    public void onLoad() {
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        this.getServer().getCommandMap().register("fawe", new Commands.Pos1Command());
        this.getServer().getCommandMap().register("fawe", new Commands.Pos2Command());
        this.getServer().getCommandMap().register("fawe", new Commands.SetCommand());
        this.getServer().getCommandMap().register("fawe", new Commands.FixBlockCommand());
        this.getLogger().info("FastAsyncWorldEdit-PNX habilitado. Comandos: //pos1, //pos2, //set, //fixblock");
    }

    @Override
    public void onDisable() {
        this.getLogger().info("FastAsyncWorldEdit-PNX deshabilitado.");
    }
}
