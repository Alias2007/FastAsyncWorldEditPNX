package com.fastasyncworldedit.pnx.platform;

/** Un comando del núcleo, independiente del servidor. */
public interface Cmd {

    String name();

    String description();

    String usage();

    /** Ejecuta el comando. Devuelve true si se manejó. */
    boolean run(Actor sender, String label, String[] args);
}
