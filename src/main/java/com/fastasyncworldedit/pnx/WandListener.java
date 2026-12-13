package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.Interact;
import com.fastasyncworldedit.pnx.platform.PlayerRef;
import com.fastasyncworldedit.pnx.platform.World;

/**
 * Click izquierdo con la hacha: pos1. Click derecho: pos2. No se coloca ni rompe el bloque.
 */
public final class WandListener {

    private WandListener() {
    }

    public static void handle(Interact event) {
        if (!Wand.isWand(event)) {
            return;
        }
        if (event.action() != Interact.Action.LEFT_CLICK_BLOCK
                && event.action() != Interact.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        event.cancel();

        PlayerRef player = event.player();
        World world = event.world();
        Selections.Point point = new Selections.Point(world, event.x(), event.y(), event.z());
        if (event.action() == Interact.Action.LEFT_CLICK_BLOCK) {
            Selections.setPos1(player.name(), point);
            player.send("§a[FAWE] §rPosición 1: " + point.x() + ", " + point.y() + ", " + point.z());
        } else {
            Selections.setPos2(player.name(), point);
            player.send("§a[FAWE] §rPosición 2: " + point.x() + ", " + point.y() + ", " + point.z());
        }
    }
}
