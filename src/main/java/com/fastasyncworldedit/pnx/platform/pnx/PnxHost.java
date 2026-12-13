package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.platform.Blocks;
import com.fastasyncworldedit.pnx.platform.Cmd;
import com.fastasyncworldedit.pnx.platform.Host;
import com.fastasyncworldedit.pnx.platform.Scheduler;
import com.fastasyncworldedit.pnx.platform.World;
import org.powernukkitx.Server;
import org.powernukkitx.level.DimensionEnum;
import org.powernukkitx.level.Level;
import org.powernukkitx.level.format.LevelConfig;
import org.powernukkitx.plugin.PluginBase;

import java.util.HashMap;
import java.util.Map;

/** Servidor PowerNukkitX. */
public final class PnxHost implements Host {

    private final PluginBase plugin;
    private final PnxBlocks blocks = new PnxBlocks();
    private final PnxScheduler scheduler;

    public PnxHost(PluginBase plugin) {
        this.plugin = plugin;
        this.scheduler = new PnxScheduler(Server.getInstance());
    }

    private static Server server() {
        return Server.getInstance();
    }

    @Override
    public World world(String name) {
        Level level = server().getLevelByName(name);
        return level == null ? null : new PnxWorld(level);
    }

    @Override
    public boolean loadWorld(String name) {
        if (server().getLevelByName(name) == null) {
            server().loadLevel(name);
        }
        return server().getLevelByName(name) != null;
    }

    @Override
    public boolean createVoidWorld(String name) {
        Map<Integer, LevelConfig.GeneratorConfig> generators = new HashMap<>(1);
        generators.put(0, new LevelConfig.GeneratorConfig("void", 0L, false,
                LevelConfig.AntiXrayMode.LOW, true, DimensionEnum.OVERWORLD.getDimensionData(), Map.of()));
        return server().generateLevel(name, new LevelConfig("leveldb", true, generators))
                && server().getLevelByName(name) != null;
    }

    @Override
    public World defaultWorld() {
        Level level = server().getDefaultLevel();
        return level == null ? null : new PnxWorld(level);
    }

    @Override
    public String dataFolder() {
        return server().getDataPath();
    }

    @Override
    public String pluginFolder() {
        return plugin.getDataFolder().getPath();
    }

    @Override
    public Blocks blocks() {
        return blocks;
    }

    @Override
    public Scheduler scheduler() {
        return scheduler;
    }

    @Override
    public void register(Cmd command) {
        server().getCommandMap().register("fawe", new PnxCmd(command));
    }

    @Override
    public void log(String message) {
        plugin.getLogger().info(message);
    }

    /** Registra el listener de eventos de PNX. Lo llama el plugin al habilitarse. */
    public void listen() {
        plugin.getServer().getPluginManager().registerEvents(new PnxEvents(), plugin);
    }
}
