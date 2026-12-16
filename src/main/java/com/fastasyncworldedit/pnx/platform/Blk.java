package com.fastasyncworldedit.pnx.platform;

import java.util.Map;

/**
 * Un bloque como lo ve el núcleo: id canónico (p. ej. "minecraft:stone"), estados como texto y si es un bloque que
 * el servidor no conoce. Es inmutable; el servidor guarda el bloque nativo por dentro.
 */
public interface Blk {

    /** Id canónico, con el prefijo minecraft:. */
    String id();

    /** Identificador para reportes, con datos numéricos si el estado es desconocido. */
    default String diagnosticId() {
        return id();
    }

    /** Estados del bloque, vacíos si no tiene. Nunca null. */
    Map<String, String> states();

    /** True si el servidor no tiene este bloque (se lee como desconocido). */
    boolean unknown();

    /**
     * False para estados de esquemas que el servidor no puede materializar. Se conservan
     * en el portapapeles, pero nunca se colocan como un bloque sustituto.
     */
    default boolean placeable() {
        return true;
    }

    /** Clave estable de la variante (id y estados), para comparar y guardar en un historial. */
    long runtimeKey();
}
