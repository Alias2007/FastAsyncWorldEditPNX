package com.fastasyncworldedit.pnx.platform.nukkitmot;

import cn.nukkit.Server;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.scheduler.AsyncTask;
import cn.nukkit.scheduler.TaskHandler;
import com.fastasyncworldedit.pnx.platform.Scheduler;

final class NukkitMotScheduler implements Scheduler {
    private final Plugin plugin;
    NukkitMotScheduler(PluginBase plugin) { this.plugin = plugin; }

    @Override public TaskHandle repeat(Runnable task) {
        TaskHandler handler = Server.getInstance().getScheduler().scheduleRepeatingTask(plugin, task, 1);
        return handler::cancel;
    }

    @Override public void async(Runnable work, Runnable done) {
        Server.getInstance().getScheduler().scheduleAsyncTask(plugin, new AsyncTask() {
            @Override public void onRun() { work.run(); }
            @Override public void onCompletion(Server server) { done.run(); }
        });
    }
}
