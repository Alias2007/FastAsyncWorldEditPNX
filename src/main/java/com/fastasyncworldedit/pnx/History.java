package com.fastasyncworldedit.pnx;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Historial por jugador para //undo y //redo.
 * Una operación nueva borra el historial de rehacer.
 */
public final class History {

    /** Operaciones guardadas por jugador y por pila. */
    public static final int MAX_ENTRIES = 20;

    /**
     * Bloques guardados en memoria por pila. La operación más reciente siempre se conserva,
     * aunque supere este tope.
     */
    public static final long MAX_MEMORY_CHANGES = 2_000_000L;

    /** Bytes guardados en disco por pila (operaciones por lotes). */
    public static final long MAX_DISK_BYTES = 4L * 1024 * 1024 * 1024;

    private static final Map<String, Deque<RegionEditor.Edit>> UNDO = new ConcurrentHashMap<>();
    private static final Map<String, Deque<RegionEditor.Edit>> REDO = new ConcurrentHashMap<>();

    private History() {
    }

    /** Guarda una operación nueva y borra lo que se podía rehacer. */
    public static synchronized void push(String player, RegionEditor.Edit edit) {
        if (edit.changed() == 0) {
            return;
        }
        discardAll(REDO.remove(player));
        pushUndo(player, edit);
    }

    public static synchronized void pushUndo(String player, RegionEditor.Edit edit) {
        Deque<RegionEditor.Edit> deque = UNDO.computeIfAbsent(player, k -> new ArrayDeque<>());
        deque.push(edit);
        trim(deque);
    }

    public static synchronized void pushRedo(String player, RegionEditor.Edit edit) {
        Deque<RegionEditor.Edit> deque = REDO.computeIfAbsent(player, k -> new ArrayDeque<>());
        deque.push(edit);
        trim(deque);
    }

    public static synchronized Optional<RegionEditor.Edit> popUndo(String player) {
        return pop(UNDO, player);
    }

    public static synchronized Optional<RegionEditor.Edit> popRedo(String player) {
        return pop(REDO, player);
    }

    /** Borra todo el historial de deshacer y rehacer del jugador, y sus archivos temporales. */
    public static synchronized void clear(String player) {
        discardAll(UNDO.remove(player));
        discardAll(REDO.remove(player));
    }

    /** Quita las operaciones más antiguas hasta cumplir los topes de cantidad, memoria y disco. */
    private static void trim(Deque<RegionEditor.Edit> deque) {
        while (deque.size() > MAX_ENTRIES) {
            discard(deque.removeLast());
        }
        while (deque.size() > 1 && (memoryOf(deque) > MAX_MEMORY_CHANGES || diskOf(deque) > MAX_DISK_BYTES)) {
            discard(deque.removeLast());
        }
    }

    private static long memoryOf(Deque<RegionEditor.Edit> deque) {
        long total = 0;
        for (RegionEditor.Edit edit : deque) {
            total += edit.changes().inMemory();
        }
        return total;
    }

    private static long diskOf(Deque<RegionEditor.Edit> deque) {
        long total = 0;
        for (RegionEditor.Edit edit : deque) {
            total += edit.changes().diskBytes();
        }
        return total;
    }

    private static void discard(RegionEditor.Edit edit) {
        edit.changes().discard();
    }

    private static void discardAll(Deque<RegionEditor.Edit> deque) {
        if (deque == null) {
            return;
        }
        for (RegionEditor.Edit edit : deque) {
            discard(edit);
        }
    }

    private static Optional<RegionEditor.Edit> pop(Map<String, Deque<RegionEditor.Edit>> map, String player) {
        Deque<RegionEditor.Edit> deque = map.get(player);
        if (deque == null || deque.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(deque.pop());
    }
}
