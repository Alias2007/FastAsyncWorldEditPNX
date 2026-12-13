package com.fastasyncworldedit.pnx.platform;

/** Quien ejecuta un comando: un jugador o la consola. */
public interface Actor {

    String name();

    void send(String message);

    /** El jugador, o null si es la consola. */
    PlayerRef player();
}
