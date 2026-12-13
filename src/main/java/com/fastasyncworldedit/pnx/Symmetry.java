package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.RegionEditor.Change;
import com.fastasyncworldedit.pnx.RegionEditor.Edit;
import com.fastasyncworldedit.pnx.platform.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simetría tipo Axion. //symmetry &lt;1|2|3&gt; arma un clic: el siguiente clic derecho sobre un bloque fija el
 * centro del espejo. Mientras esté activa, las brochas se aplican también en los puntos reflejados.
 *
 * <p>Modos:
 * <ul>
 *     <li><b>1</b>: norte y sur (refleja en Z, el plano del espejo es z = centro).</li>
 *     <li><b>2</b>: este y oeste (refleja en X, el plano del espejo es x = centro).</li>
 *     <li><b>3</b>: los cuatro lados (refleja en X y en Z).</li>
 * </ul>
 * La altura nunca se refleja: el espejo es un plano vertical.
 */
public final class Symmetry {

    /** Eje de reflexión. */
    public enum Axis {
        X,
        Z
    }

    /** Centro del espejo: bloque marcado con el clic y ejes de reflexión del modo elegido. */
    public record Anchor(World level, int x, int y, int z, List<Axis> axes) {
    }

    private static final Map<String, List<Axis>> PENDING = new ConcurrentHashMap<>();
    private static final Map<String, Anchor> ANCHORS = new ConcurrentHashMap<>();

    private Symmetry() {
    }

    /**
     * Traduce el modo del comando: 1 = norte-sur, 2 = este-oeste, 3 = los cuatro lados.
     */
    public static Optional<List<Axis>> parseMode(String input) {
        if (input == null) {
            return Optional.empty();
        }
        switch (input.trim()) {
            case "1":
                return Optional.of(List.of(Axis.Z));
            case "2":
                return Optional.of(List.of(Axis.X));
            case "3":
                return Optional.of(List.of(Axis.X, Axis.Z));
            default:
                return Optional.empty();
        }
    }

    /** Nombre del modo para mostrar en el chat. */
    public static String modeLabel(List<Axis> axes) {
        if (axes.size() > 1) {
            return "3 (los cuatro lados)";
        }
        return axes.get(0) == Axis.X ? "2 (este y oeste)" : "1 (norte y sur)";
    }

    /** Espera el siguiente clic derecho del jugador para fijar el centro. */
    public static void arm(String player, List<Axis> axes) {
        PENDING.put(player, axes);
    }

    public static Optional<List<Axis>> pending(String player) {
        return Optional.ofNullable(PENDING.get(player));
    }

    /** Fija el centro en el bloque clicado y deja de esperar clics. */
    public static void setAnchor(String player, Anchor anchor) {
        PENDING.remove(player);
        ANCHORS.put(player, anchor);
    }

    public static Optional<Anchor> anchor(String player) {
        return Optional.ofNullable(ANCHORS.get(player));
    }

    /** Apaga la simetría y cancela cualquier clic pendiente. */
    public static void clear(String player) {
        PENDING.remove(player);
        ANCHORS.remove(player);
    }

    /**
     * Puntos donde aplicar una operación centrada en (x, y, z): el original y, si la simetría está activa en ese
     * mundo, sus reflejos según el modo. Los puntos sobre el plano no se duplican.
     */
    public static List<int[]> centers(String player, World level, int x, int y, int z) {
        List<int[]> out = new ArrayList<>();
        out.add(new int[]{x, y, z});
        Anchor anchor = ANCHORS.get(player);
        if (anchor == null || !anchor.level().equals(level)) {
            return out;
        }
        for (Axis axis : anchor.axes()) {
            int size = out.size();
            for (int i = 0; i < size; i++) {
                int[] p = out.get(i);
                int nx = axis == Axis.X ? 2 * anchor.x() - p[0] : p[0];
                int nz = axis == Axis.Z ? 2 * anchor.z() - p[2] : p[2];
                if ((nx != p[0] || nz != p[2]) && !contains(out, nx, nz)) {
                    out.add(new int[]{nx, y, nz});
                }
            }
        }
        return out;
    }

    private static boolean contains(List<int[]> points, int x, int z) {
        for (int[] p : points) {
            if (p[0] == x && p[2] == z) {
                return true;
            }
        }
        return false;
    }

    /**
     * Une varias ediciones en una sola para el historial. Si dos operaciones tocan el mismo bloque, se conserva
     * el primer estado anterior, para que //undo restaure el original.
     */
    public static Edit merge(World level, List<Edit> edits) {
        Map<String, Change> first = new LinkedHashMap<>();
        long scanned = 0;
        for (Edit edit : edits) {
            scanned += edit.scanned();
            for (Change change : edit.changes()) {
                first.putIfAbsent(change.x() + "," + change.y() + "," + change.z(), change);
            }
        }
        return new Edit(level, scanned, new ChangeLog().addAll(first.values()));
    }
}
