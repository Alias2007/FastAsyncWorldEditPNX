package com.fastasyncworldedit.pnx;

import org.powernukkitx.Player;
import org.powernukkitx.block.Block;
import org.powernukkitx.event.EventHandler;
import org.powernukkitx.event.Listener;
import org.powernukkitx.event.player.PlayerInteractEvent;
import org.powernukkitx.math.BlockFace;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Clic derecho con la brocha: aplica la forma sobre la cara del bloque en la que haces clic.
 * El clic se cancela para no colocar ni romper bloques por otro lado.
 */
public final class BrushListener implements Listener {

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        // Con //symmetry armado, el siguiente clic derecho sobre un bloque fija el centro del espejo.
        if (event.getAction() == PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK
                && event.getBlock() != null
                && Symmetry.pending(event.getPlayer().getName()).isPresent()) {
            event.setCancelled();
            Block center = event.getBlock();
            List<Symmetry.Axis> axes = Symmetry.pending(event.getPlayer().getName()).get();
            Symmetry.setAnchor(event.getPlayer().getName(), new Symmetry.Anchor(center.getLevel(),
                    center.getFloorX(), center.getFloorY(), center.getFloorZ(), axes));
            event.getPlayer().sendMessage("§a[FAWE] §rCentro de simetría fijado en "
                    + center.getFloorX() + ", " + center.getFloorY() + ", " + center.getFloorZ()
                    + " (modo " + Symmetry.modeLabel(axes) + ").");
            return;
        }
        if (!Brush.isTool(event.getItem())) {
            return;
        }
        if (event.getAction() != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) {
            event.setCancelled();
            return;
        }
        event.setCancelled();

        Block clicked = event.getBlock();
        Player player = event.getPlayer();
        if (clicked == null) {
            return;
        }
        Optional<Brush.Settings> settings = Brush.getSettings(player.getName());
        if (settings.isEmpty()) {
            player.sendMessage("§c[FAWE] §rConfigura la brocha primero: //brush <bloque> [radio] [forma]");
            return;
        }
        Block template = RegionEditor.resolve(settings.get().blockId());
        if (template == null) {
            player.sendMessage("§c[FAWE] §rEl bloque de la brocha ya no existe en PNX: "
                    + settings.get().blockId());
            return;
        }

        // Centra la brocha justo fuera de la cara clicada.
        BlockFace face = event.getFace();
        int ox = face == null ? 0 : face.getXOffset();
        int oy = face == null ? 0 : face.getYOffset();
        int oz = face == null ? 0 : face.getZOffset();
        int cx = clicked.getFloorX() + ox;
        int cy = clicked.getFloorY() + oy;
        int cz = clicked.getFloorZ() + oz;

        try {
            // Con simetría activa, la brocha también se aplica en el punto reflejado.
            List<int[]> centers = Symmetry.centers(player.getName(), clicked.getLevel(), cx, cy, cz);
            List<RegionEditor.Edit> edits = new ArrayList<>();
            for (int[] c : centers) {
                edits.add(Brush.apply(clicked.getLevel(), c[0], c[1], c[2], settings.get(), template));
            }
            RegionEditor.Edit edit = edits.size() == 1
                    ? edits.get(0)
                    : Symmetry.merge(clicked.getLevel(), edits);
            History.push(player.getName(), edit);
            String suffix = edits.size() > 1 ? " (con simetría)" : "";
            player.sendMessage("§a[FAWE] §r" + edit.changed() + " bloques con la brocha" + suffix);
        } catch (RuntimeException e) {
            player.sendMessage("§c[FAWE] §r" + e.getMessage());
        }
    }
}
