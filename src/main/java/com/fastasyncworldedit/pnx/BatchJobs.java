package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.*;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Operaciones por lotes en curso, una por jugador. Cada tick avanza cada una durante un tiempo fijo
 * y avisa del progreso cada 10%.
 */
public final class BatchJobs {

    private static final Map<String, Running> RUNNING = new ConcurrentHashMap<>();

    private BatchJobs() {
    }

    /** Estado de una operación en curso. */
    private static final class Running {
        final Actor sender;
        final String summary;
        final BatchJob job;
        final Consumer<RegionEditor.Edit> onDone;
        Scheduler.TaskHandle handler;
        int lastBucket;
        boolean done;

        Running(Actor sender, String summary, BatchJob job, Consumer<RegionEditor.Edit> onDone) {
            this.sender = sender;
            this.summary = summary;
            this.job = job;
            this.onDone = onDone;
        }
    }

    public static boolean isRunning(String player) {
        return RUNNING.containsKey(player);
    }

    /**
     * Empieza una operación por lotes para el jugador. Hay que comprobar antes con {@link #isRunning}.
     *
     * @param summary descripción que se muestra al terminar, por ejemplo "bloques cambiados a stone"
     * @param onDone  recibe la operación al terminar (completa, cancelada o con error) para guardarla
     */
    public static void start(String player, Actor sender, String summary, BatchJob job,
            Consumer<RegionEditor.Edit> onDone) {
        try {
            // Antes de tocar el mundo: si el //undo no cabe en disco, la operación no empieza.
            ChangeLog.checkUndoSpace(job.total());
        } catch (IOException e) {
            say(sender, Commands.ERR + "No se inicia la operación: " + e.getMessage());
            return;
        }
        Running run = new Running(sender, summary, job, onDone);
        RUNNING.put(player, run);
        say(sender, Commands.OK + "Operación por lotes iniciada: " + summary + " (" + fmt(job.total())
                + " posiciones). Usa //cancel para detenerla.");
        try {
            run.handler = Platform.host().scheduler().repeat(() -> tick(player, run));
        } catch (RuntimeException e) {
            RUNNING.remove(player, run);
            throw e;
        }
    }

    /**
     * Pide cancelar la operación del jugador. Se detiene en el siguiente tick y lo ya cambiado
     * queda en el historial.
     *
     * @return false si el jugador no tiene ninguna operación en curso
     */
    public static boolean cancel(String player) {
        Running run = RUNNING.get(player);
        if (run == null) {
            return false;
        }
        run.job.cancel();
        return true;
    }

    private static void tick(String player, Running run) {
        if (run.done) {
            return;
        }
        try {
            if (!run.job.step()) {
                reportProgress(run);
                return;
            }
            finish(player, run);
        } catch (RuntimeException e) {
            // Un fallo inesperado detiene la tarea para no repetir el error en cada tick.
            stop(player, run);
            say(run.sender, Commands.ERR + "Error interno en la operación por lotes: " + e);
        }
    }

    /**
     * Detiene y cierra la operación del jugador en el mismo instante, sin esperar al siguiente tick.
     * Lo usa al desconectarse para que el resultado entre en el historial antes de limpiarlo.
     */
    public static void stopNow(String player) {
        Running run = RUNNING.get(player);
        if (run != null) {
            run.job.cancel();
            finish(player, run);
        }
    }

    private static void finish(String player, Running run) {
        if (run.done) {
            return;
        }
        run.done = true;
        stop(player, run);
        RegionEditor.Edit edit = run.job.result();
        BatchJob job = run.job;
        if (job.error() != null) {
            say(run.sender, Commands.ERR + "La operación se detuvo por un error: " + job.error().getMessage()
                    + ". Lo ya procesado queda en el historial (//undo o //redo).");
        } else if (job.cancelled()) {
            say(run.sender, Commands.OK + "Cancelada tras " + fmt(job.scanned()) + " de " + fmt(job.total())
                    + " posiciones. Lo ya cambiado (" + fmt(job.changed())
                    + " bloques) queda en el historial (//undo o //redo).");
        } else {
            say(run.sender, Commands.OK + "Terminada: " + fmt(job.changed()) + " " + run.summary
                    + " (revisados " + fmt(job.scanned()) + ")" + Commands.failureNote(job.failed()));
        }
        if (edit.changed() > 0) {
            run.onDone.accept(edit);
        }
    }

    private static void stop(String player, Running run) {
        if (run.handler != null) {
            run.handler.cancel();
        }
        RUNNING.remove(player, run);
    }

    private static void reportProgress(Running run) {
        long total = run.job.total();
        if (total <= 0) {
            return;
        }
        int percent = (int) Math.min(100, run.job.scanned() * 100 / total);
        int bucket = percent / 10 * 10;
        if (bucket > run.lastBucket && bucket < 100) {
            run.lastBucket = bucket;
            say(run.sender, Commands.OK + "Progreso " + bucket + "% (" + fmt(run.job.scanned()) + " de "
                    + fmt(total) + ")");
        }
    }

    /** El remitente puede haberse desconectado: un mensaje que no se entrega no detiene la operación. */
    private static void say(Actor sender, String message) {
        try {
            sender.send(message);
        } catch (RuntimeException ignored) {
            // Nada que hacer: la operación sigue o termina igualmente.
        }
    }

    private static String fmt(long n) {
        return String.format("%,d", n);
    }
}
