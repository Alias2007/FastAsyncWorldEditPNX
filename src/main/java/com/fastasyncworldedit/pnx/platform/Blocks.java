package com.fastasyncworldedit.pnx.platform;

import java.util.Map;

/** Fábrica de bloques del servidor, con el registro de ids que el servidor conoce. */
public interface Blocks {

    /**
     * Id canónico registrado para una entrada (con o sin "minecraft:").
     *
     * @return el id registrado, o null si el servidor no lo tiene
     */
    String canonicalId(String input);

    /** Bloque de un id canónico ya registrado. Null si no se puede crear. */
    Blk get(String canonicalId);

    /**
     * Intenta materializar un bloque con sus estados originales. Los adaptadores antiguos
     * conservan el bloque base como compatibilidad.
     *
     * @param dataVersion versión de estados de la edición de origen; 0 usa la paleta actual
     */
    default Blk getState(String canonicalId, Map<String, String> states, int dataVersion) {
        return get(canonicalId);
    }

    /** True si el servidor tiene registrado este id canónico. */
    boolean registered(String id);
}
