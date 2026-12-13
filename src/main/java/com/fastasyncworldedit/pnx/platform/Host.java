package com.fastasyncworldedit.pnx.platform;

/**
 * Lo que el núcleo necesita del servidor: mundos, bloques, jugadores, comandos y tareas. Cada servidor (PNX,
 * Nukkit-MOT) implementa esta interfaz en su propio paquete; el núcleo no importa nada del servidor.
 */
public interface Host {

    /** Mundo cargado por nombre, o null si no está cargado. */
    World world(String name);

    /** Carga un mundo que existe en worlds/. Devuelve true si quedó cargado. */
    boolean loadWorld(String name);

    /** Crea un mundo vacío (generador void, sin terreno) y lo deja cargado. Devuelve true si se creó. */
    boolean createVoidWorld(String name);

    /** Mundo por defecto del servidor, o null. */
    World defaultWorld();

    /** Carpeta de datos del servidor (la que contiene worlds/). */
    String dataFolder();

    /** Carpeta propia del plugin (para schematic/ y demás archivos). */
    String pluginFolder();

    /** Tabla de bloques de este servidor. */
    Blocks blocks();

    Scheduler scheduler();

    /** Registra un comando en el servidor. */
    void register(Cmd command);

    /** Aviso al log del servidor. */
    void log(String message);
}
