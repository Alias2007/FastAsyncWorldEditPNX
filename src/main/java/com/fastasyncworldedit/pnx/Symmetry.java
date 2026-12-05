package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.RegionEditor.Change;
import com.fastasyncworldedit.pnx.RegionEditor.Edit;
import org.powernukkitx.level.Level;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simetría tipo Axion. //symmetry &lt;dirección&gt; arma un clic: el siguiente clic derecho sobre un bloque
 * fija el centro del espejo. Mientras esté activa, las brochas se aplican también en el punto reflejado.
 *
 * <p>Las direcciones indican el eje que se refleja: <b>este/oeste</b> refleja en X (el plano del espejo es
 * x = centro), <b>norte/sur</b> refleja en Z (el plano del espejo es z = centro). La altura no se refleja.
 */
public final class Symmetry {

    /** Eje de reflexión. */
    public enum Axis {
        X("este-oeste"),
        Z("norte-sur");

        private final String label;

        Axis(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** Acepta direcciones en español e inglés, y X/Z directamente. */
        public static Optional<Axis> parse(String input) {
            if (input == null) {
                return Optional.empty();
            }
            switch (input.toLowerCase(Locale.ROOT)) {
                case "este", "oeste", "east", "west", "x":
                    return Optional.of(X);
                case "norte", "sur", "north", "south", "z":
                    return Optional.of(Z);
                default:
                    return Optional.empty();
            }
        }
    }

    /** Centro del espejo: bloque marcado con el clic y eje de reflexión. */
    public record Anchor(Level level, int x, int y, int z, Axis axis) {
    }

    private static final Map<String, Axis> PENDING = new ConcurrentHashMap<>();
    private static final Map<String, Anchor> ANCHORS = new ConcurrentHashMap<>();

    private Symmetry() {
    }

    /** Espera el siguiente clic derecho del jugador para fijar el centro. */
    public static void arm(String player, Axis axis) {
        PENDING.put(player, axis);
    }

    public static Optional<Axis> pending(String player) {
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
     * Puntos donde aplicar una operación centrada en (x, y, z): el original y, si la simetría está activa
     * en ese mundo y el punto no está sobre el plano, su reflejo.
     */
    public static List<int[]> centers(String player, Level level, int x, int y, int z) {
        List<int[]> out = new ArrayList<>();
        out.add(new int[]{x, y, z});
        Anchor anchor = ANCHORS.get(player);
        if (anchor == null || !anchor.level().equals(level)) {
            return out;
        }
        int mx = x;
        int mz = z;
        if (anchor.axis() == Axis.X) {
            mx = 2 * anchor.x() - x;
        } else {
            mz = 2 * anchor.z() - z;
        }
        if (mx != x || mz != z) {
            out.add(new int[]{mx, y, mz});
        }
        return out;
    }

    /**
     * Une varias ediciones en una sola para el historial. Si dos operaciones tocan el mismo bloque, se conserva
     * el primer estado anterior, para que //undo restaure el original.
     */
    public static Edit merge(Level level, List<Edit> edits) {
        Map<String, Change> first = new LinkedHashMap<>();
        long scanned = 0;
        for (Edit edit : edits) {
            scanned += edit.scanned();
            for (Change change : edit.changes()) {
                first.putIfAbsent(change.x() + "," + change.y() + "," + change.z(), change);
            }
        }
        return new Edit(level, scanned, new ArrayList<>(first.values()));
    }
}
