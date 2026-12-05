package com.fastasyncworldedit.pnx;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Historial de operaciones por jugador para //undo.
 */
public final class History {

    /** Operaciones guardadas por jugador. */
    public static final int MAX_ENTRIES = 20;

    private static final Map<String, Deque<RegionEditor.Edit>> HISTORY = new ConcurrentHashMap<>();

    private History() {
    }

    public static synchronized void push(String player, RegionEditor.Edit edit) {
        if (edit.changed() == 0) {
            return;
        }
        Deque<RegionEditor.Edit> deque = HISTORY.computeIfAbsent(player, k -> new ArrayDeque<>());
        deque.push(edit);
        while (deque.size() > MAX_ENTRIES) {
            deque.removeLast();
        }
    }

    public static synchronized Optional<RegionEditor.Edit> pop(String player) {
        Deque<RegionEditor.Edit> deque = HISTORY.get(player);
        if (deque == null || deque.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(deque.pop());
    }
}
