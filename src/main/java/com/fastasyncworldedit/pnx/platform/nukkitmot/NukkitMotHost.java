package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.Server;
import cn.nukkit.level.Level;
import cn.nukkit.level.generator.Void;
import cn.nukkit.plugin.PluginBase;
import com.fastasyncworldedit.pnx.platform.*;

public final class NukkitMotHost implements Host {
    private final PluginBase plugin;
    private final NukkitMotBlocks blocks = new NukkitMotBlocks();
    private final NukkitMotScheduler scheduler;

    public NukkitMotHost(PluginBase plugin) {
        this.plugin = plugin;
        this.scheduler = new NukkitMotScheduler(plugin);
    }

    private Server server() { return plugin.getServer(); }

    @Override public World world(String name) {
        Level level = server().getLevelByName(name);
        return level == null ? null : new NukkitMotWorld(level);
    }

    @Override public boolean loadWorld(String name) {
        if (server().getLevelByName(name) == null) {
            server().loadLevel(name);
        }
        return server().getLevelByName(name) != null;
    }

    @Override public boolean createVoidWorld(String name) {
        if (server().getLevelByName(name) != null || server().isLevelGenerated(name)) return false;
        boolean generated = server().generateLevel(name, System.currentTimeMillis(), Void.class);
        return generated && server().getLevelByName(name) != null;
    }

    @Override public World defaultWorld() {
        Level level = server().getDefaultLevel();
        return level == null ? null : new NukkitMotWorld(level);
    }

    @Override public String dataFolder() { return server().getDataPath(); }
    @Override public String pluginFolder() { return plugin.getDataFolder().getPath(); }
    @Override public Blocks blocks() { return blocks; }
    @Override public Scheduler scheduler() { return scheduler; }

    @Override public void register(Cmd command) {
        // Conserva el estilo WorldEdit //comando y también permite /comando.
        server().getCommandMap().register("fawe", new NukkitMotCmd(command));
        String plainName = command.name().startsWith("/")
                ? command.name().substring(1) : command.name();
        if (!plainName.equals(command.name())) {
            server().getCommandMap().register("fawe", new NukkitMotCmd(command, plainName));
        }
    }

    @Override public void log(String message) { plugin.getLogger().info(message); }

    public void listen() {
        server().getPluginManager().registerEvents(new NukkitMotEvents(), plugin);
    }
}
