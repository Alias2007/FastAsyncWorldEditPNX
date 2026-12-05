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

    /** Operaciones guardadas por jugador. */
    public static final int MAX_ENTRIES = 20;

    private static final Map<String, Deque<RegionEditor.Edit>> UNDO = new ConcurrentHashMap<>();
    private static final Map<String, Deque<RegionEditor.Edit>> REDO = new ConcurrentHashMap<>();

    private History() {
    }

    /** Guarda una operación nueva y borra lo que se podía rehacer. */
    public static synchronized void push(String player, RegionEditor.Edit edit) {
        if (edit.changed() == 0) {
            return;
        }
        REDO.remove(player);
        pushUndo(player, edit);
    }

    public static synchronized void pushUndo(String player, RegionEditor.Edit edit) {
        Deque<RegionEditor.Edit> deque = UNDO.computeIfAbsent(player, k -> new ArrayDeque<>());
        deque.push(edit);
        while (deque.size() > MAX_ENTRIES) {
            deque.removeLast();
        }
    }

    public static synchronized void pushRedo(String player, RegionEditor.Edit edit) {
        Deque<RegionEditor.Edit> deque = REDO.computeIfAbsent(player, k -> new ArrayDeque<>());
        deque.push(edit);
        while (deque.size() > MAX_ENTRIES) {
            deque.removeLast();
        }
    }

    public static synchronized Optional<RegionEditor.Edit> popUndo(String player) {
        return pop(UNDO, player);
    }

    public static synchronized Optional<RegionEditor.Edit> popRedo(String player) {
        return pop(REDO, player);
    }

    /** Borra todo el historial de deshacer y rehacer del jugador. */
    public static synchronized void clear(String player) {
        UNDO.remove(player);
        REDO.remove(player);
    }

    private static Optional<RegionEditor.Edit> pop(Map<String, Deque<RegionEditor.Edit>> map, String player) {
        Deque<RegionEditor.Edit> deque = map.get(player);
        if (deque == null || deque.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(deque.pop());
    }
}
