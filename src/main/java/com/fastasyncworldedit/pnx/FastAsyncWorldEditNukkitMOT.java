package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.nukkitmot.NukkitMotHost;
import cn.nukkit.plugin.PluginBase;

/** Punto de entrada de FastAsyncWorldEdit para Nukkit-MOT. */
public final class FastAsyncWorldEditNukkitMOT extends PluginBase {
    @Override
    public void onEnable() {
        NukkitMotHost host = new NukkitMotHost(this);
        FaweCore.enable(host);
        host.listen();
        getLogger().info("FastAsyncWorldEdit-NukkitMOT habilitado.");
    }

    @Override
    public void onDisable() {
        getLogger().info("FastAsyncWorldEdit-NukkitMOT deshabilitado.");
    }
}
