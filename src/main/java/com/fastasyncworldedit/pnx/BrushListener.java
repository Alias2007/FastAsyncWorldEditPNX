package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.Blk;
import com.fastasyncworldedit.pnx.platform.Interact;
import com.fastasyncworldedit.pnx.platform.PlayerRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Clic derecho con la brocha: aplica la forma sobre la cara del bloque en la que haces clic.
 * El clic se cancela para no colocar ni romper bloques por otro lado.
 */
public final class BrushListener {

    private BrushListener() {
    }

    public static void handle(Interact event) {
        PlayerRef player = event.player();
        String name = player.name();
        // Con //symmetry armado, el siguiente clic derecho sobre un bloque fija el centro del espejo.
        if (event.action() == Interact.Action.RIGHT_CLICK_BLOCK && Symmetry.pending(name).isPresent()) {
            event.cancel();
            List<Symmetry.Axis> axes = Symmetry.pending(name).get();
            Symmetry.setAnchor(name, new Symmetry.Anchor(event.world(), event.x(), event.y(), event.z(), axes));
            player.send("§a[FAWE] §rCentro de simetría fijado en " + event.x() + ", " + event.y() + ", " + event.z()
                    + " (modo " + Symmetry.modeLabel(axes) + ").");
            return;
        }
        if (!Brush.isTool(event)) {
            return;
        }
        if (event.action() != Interact.Action.RIGHT_CLICK_BLOCK) {
            event.cancel();
            return;
        }
        event.cancel();

        Optional<Brush.Settings> settings = Brush.getSettings(name);
        if (settings.isEmpty()) {
            player.send("§c[FAWE] §rConfigura la brocha primero: //brush <bloque> [radio] [forma]");
            return;
        }
        Blk template = RegionEditor.resolve(settings.get().blockId());
        if (template == null) {
            player.send("§c[FAWE] §rEl bloque de la brocha ya no existe en el servidor: "
                    + settings.get().blockId());
            return;
        }

        // Centra la brocha justo fuera de la cara clicada.
        int[] face = event.face();
        int ox = face == null ? 0 : face[0];
        int oy = face == null ? 0 : face[1];
        int oz = face == null ? 0 : face[2];
        int cx = event.x() + ox;
        int cy = event.y() + oy;
        int cz = event.z() + oz;

        try {
            // Con simetría activa, la brocha también se aplica en el punto reflejado.
            List<int[]> centers = Symmetry.centers(name, event.world(), cx, cy, cz);
            List<RegionEditor.Edit> edits = new ArrayList<>();
            for (int[] c : centers) {
                edits.add(Brush.apply(event.world(), c[0], c[1], c[2], settings.get(), template));
            }
            RegionEditor.Edit edit = edits.size() == 1
                    ? edits.get(0)
                    : Symmetry.merge(event.world(), edits);
            History.push(name, edit);
            String suffix = edits.size() > 1 ? " (con simetría)" : "";
            player.send("§a[FAWE] §r" + edit.changed() + " bloques con la brocha" + suffix);
        } catch (RuntimeException e) {
            player.send("§c[FAWE] §r" + e.getMessage());
        }
    }
}
