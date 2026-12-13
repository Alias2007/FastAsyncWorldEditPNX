package com.fastasyncworldedit.pnx.platform;

/** El servidor en el que corre el plugin. Se instala al arrancar y el núcleo lo consulta desde aquí. */
public final class Platform {

    private static Host host;

    private Platform() {
    }

    public static void install(Host installed) {
        host = installed;
    }

    /** @throws IllegalStateException si el plugin todavía no se habilitó */
    public static Host host() {
        if (host == null) {
            throw new IllegalStateException("El plugin todavía no se habilitó: no hay servidor instalado.");
        }
        return host;
    }
}
