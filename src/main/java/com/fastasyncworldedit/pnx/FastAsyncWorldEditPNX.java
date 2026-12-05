package com.fastasyncworldedit.pnx;

import org.powernukkitx.command.Command;
import org.powernukkitx.plugin.PluginBase;

import java.io.IOException;
import java.nio.file.Files;

public class FastAsyncWorldEditPNX extends PluginBase {

    public static FastAsyncWorldEditPNX INSTANCE;

    @Override
    public void onLoad() {
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        try {
            Files.createDirectories(Schematics.folder(this.getDataFolder()));
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo crear la carpeta schematic/ de FAWE-PNX", e);
        }
        for (Command command : Commands.all()) {
            this.getServer().getCommandMap().register("fawe", command);
        }
        this.getServer().getPluginManager().registerEvents(new WandListener(), this);
        this.getServer().getPluginManager().registerEvents(new BrushListener(), this);
        this.getServer().getPluginManager().registerEvents(new SessionListener(), this);
        this.getLogger().info("FastAsyncWorldEdit-PNX habilitado. Escribe //fawehelp para ver los comandos.");
    }

    @Override
    public void onDisable() {
        this.getLogger().info("FastAsyncWorldEdit-PNX deshabilitado.");
    }
}
