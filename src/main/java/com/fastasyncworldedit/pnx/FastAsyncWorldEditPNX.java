package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.pnx.PnxHost;
import org.powernukkitx.plugin.PluginBase;

/** Entrada del plugin en PowerNukkitX. */
public class FastAsyncWorldEditPNX extends PluginBase {

    public static FastAsyncWorldEditPNX INSTANCE;

    @Override
    public void onLoad() {
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        PnxHost host = new PnxHost(this);
        FaweCore.enable(host);
        host.listen();
    }

    @Override
    public void onDisable() {
        getLogger().info("FastAsyncWorldEdit-PNX deshabilitado.");
    }
}
