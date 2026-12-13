package com.fastasyncworldedit.pnx.platform;

/** Un mundo cargado, visto desde el núcleo con coordenadas enteras. */
public interface World {

    String name();

    /** Bloque en (x, y, z), o null si no se puede leer (chunk sin cargar o fuera del mundo). */
    Blk block(int x, int y, int z);

    /** Pone un bloque. Devuelve false si no se pudo (fuera de la altura del mundo o con error). */
    boolean setBlock(int x, int y, int z, Blk block);

    /** True si y está dentro de la altura del mundo. */
    boolean inYRange(int y);

    /** Genera o carga el chunk, para poder escribir en él sin que el terreno lo sobrescriba. */
    void prepareChunk(int chunkX, int chunkZ);

    /** Punto seguro para aparecer en el mundo. */
    int[] safeSpawn();

    /** Acceso a los chunks guardados del mundo. */
    ChunkStore chunks();
}
