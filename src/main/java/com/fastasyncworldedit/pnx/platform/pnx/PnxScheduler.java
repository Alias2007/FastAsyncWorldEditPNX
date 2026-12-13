package com.fastasyncworldedit.pnx.platform.pnx;

import com.fastasyncworldedit.pnx.platform.Scheduler;
import org.powernukkitx.Server;
import org.powernukkitx.scheduler.AsyncTask;
import org.powernukkitx.scheduler.TaskHandler;

/** Tareas de PNX. */
final class PnxScheduler implements Scheduler {

    private final Server server;

    PnxScheduler(Server server) {
        this.server = server;
    }

    @Override
    public TaskHandle repeat(Runnable task) {
        TaskHandler handler = server.getScheduler().scheduleRepeatingTask(task, 1, false);
        return handler::cancel;
    }

    @Override
    public void async(Runnable work, Runnable done) {
        server.getScheduler().scheduleAsyncTask(new AsyncTask() {
            @Override
            public void onRun() {
                work.run();
            }

            @Override
            public void onCompletion(Server s) {
                done.run();
            }
        });
    }
}
