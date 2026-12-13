package com.fastasyncworldedit.pnx.platform;

/** Tareas del servidor: repetidas en el hilo principal, o trabajo asíncrono que vuelve al hilo principal. */
public interface Scheduler {

    /** Ejecuta {@code task} cada tick, desde el siguiente tick. Devuelve el handle para cancelarla. */
    TaskHandle repeat(Runnable task);

    /** Ejecuta {@code work} fuera del hilo principal y luego {@code done} en el hilo principal. */
    void async(Runnable work, Runnable done);

    interface TaskHandle {
        void cancel();
    }
}
