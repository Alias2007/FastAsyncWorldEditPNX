package com.fastasyncworldedit.pnx.platform;

/** Un mundo cargado, visto desde el núcleo con coordenadas enteras. */
public interface World {

    String name();

    /**
     * Compara mundos aunque el adaptador se haya creado de nuevo para la misma dimensión.
     * Los nombres de mundo son únicos dentro de un servidor Nukkit.
     */
    default boolean sameWorld(World other) {
        return other != null && (this == other || name().equalsIgnoreCase(other.name()));
    }

    /** Bloque en (x, y, z), o null si no se puede leer. */
    Blk block(int x, int y, int z);

    /** Lee una capa del bloque; los adaptadores antiguos exponen al menos la capa principal. */
    default Blk block(int x, int y, int z, int layer) {
        return layer == 0 ? block(x, y, z) : null;
    }

    /** Pone un bloque. Devuelve false si no se pudo escribir. */
    boolean setBlock(int x, int y, int z, Blk block);

    /** Pone un bloque en una capa concreta. */
    default boolean setBlock(int x, int y, int z, int layer, Blk block) {
        return layer == 0 && setBlock(x, y, z, block);
    }

    /** Última capa admitida por el mundo; 0 significa que solo existe la capa principal. */
    default int maxBlockLayer() {
        return 0;
    }

    /**
     * Datos internos de un bloque para diagnóstico (id crudo, paleta del servidor). Null si el adaptador no los tiene.
     */
    default String debugBlock(int x, int y, int z, int layer) {
        return null;
    }

    /** True si y está dentro de la altura del mundo. */
    boolean inYRange(int y);

    /** Genera o carga el chunk, para poder escribir en él sin que el terreno lo sobrescriba. */
    void prepareChunk(int chunkX, int chunkZ);

    /** Punto seguro para aparecer en el mundo. */
    int[] safeSpawn();

    /** Acceso a los chunks guardados del mundo. */
    ChunkStore chunks();
}
