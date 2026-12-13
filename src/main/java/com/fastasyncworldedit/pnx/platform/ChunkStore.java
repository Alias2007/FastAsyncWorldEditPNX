package com.fastasyncworldedit.pnx.platform;

/** Carga, guardado y descarga de chunks de un mundo. */
public interface ChunkStore {

    /** Carga el chunk sin generarlo. Devuelve false si no existe. */
    boolean load(int chunkX, int chunkZ);

    boolean isLoaded(int chunkX, int chunkZ);

    /** Secciones (de 16 bloques de alto) que tienen algún bloque, por su y. Null si el chunk no está cargado. */
    int[] nonEmptySections(int chunkX, int chunkZ);

    /** Guarda el chunk en disco. */
    void save(int chunkX, int chunkZ);

    /** Descarga el chunk. Con {@code safe}, el servidor no lo vuelve a guardar. */
    void unload(int chunkX, int chunkZ, boolean safe);

    /**
     * Chunks guardados del mundo, empaquetados con {@code WorldScan.pack}. Lee la base sin cargarlos. Puede tardar
     * mucho: se llama desde un hilo asíncrono.
     *
     * @throws Exception si el formato del mundo no se puede leer
     */
    long[] stored() throws Exception;
}
