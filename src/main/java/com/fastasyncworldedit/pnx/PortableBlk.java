package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.Blk;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bloque original conservado desde un esquema cuando el servidor no puede crearlo.
 * No representa piedra, aire ni otro sustituto: guarda el nombre/estados originales y,
 * para MCEdit clásico, el ID y metadato numéricos exactos.
 */
public final class PortableBlk implements Blk {
    private final String id;
    private final Map<String, String> states;
    private final int legacyId;
    private final int legacyData;

    public PortableBlk(String id, Map<String, String> states) {
        this(id, states, -1, -1);
    }

    public PortableBlk(String id, Map<String, String> states, int legacyId, int legacyData) {
        this.id = id == null || id.isBlank() ? "minecraft:unknown" : normalize(id);
        this.states = states == null || states.isEmpty()
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(states));
        this.legacyId = legacyId;
        this.legacyData = legacyData;
    }

    private static String normalize(String name) {
        return name.indexOf(':') >= 0 ? name : "minecraft:" + name;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String diagnosticId() {
        return legacyId >= 0
                ? id + " [legacy=" + legacyId + ":" + legacyData + ", sin soporte]"
                : id + " [sin soporte, se conserva en el esquema]";
    }

    @Override
    public Map<String, String> states() {
        return states;
    }

    @Override
    public boolean unknown() {
        return true;
    }

    @Override
    public boolean placeable() {
        return false;
    }

    public int legacyId() {
        return legacyId;
    }

    public int legacyData() {
        return legacyData;
    }

    @Override
    public long runtimeKey() {
        long hash = id.hashCode();
        hash = 31 * hash + states.hashCode();
        hash = 31 * hash + legacyId;
        hash = 31 * hash + legacyData;
        return hash;
    }
}
