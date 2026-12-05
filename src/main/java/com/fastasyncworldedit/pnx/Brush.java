package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.RegionEditor.Edit;
import org.powernukkitx.block.Block;
import org.powernukkitx.item.Item;
import org.powernukkitx.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brochas (//brush): aplican una forma de bloques centrada donde haces clic derecho con la herramienta.
 */
public final class Brush {

    /** Radio máximo, para que una pincelada no supere unos miles de bloques. */
    public static final int MAX_RADIUS = 15;
    public static final int DEFAULT_RADIUS = 3;

    public static final String ITEM_ID = "minecraft:golden_shovel";
    public static final String NAME = "§eBrocha FAWE";

    private static final Map<String, Settings> SETTINGS = new ConcurrentHashMap<>();

    private Brush() {
    }

    public enum Shape {
        /** Esfera de radio r. */
        SPHERE,
        /** Cilindro vertical de radio r y altura 2r+1. */
        CYLINDER,
        /** Cubo de lado 2r+1. */
        CUBE;

        /** @return la forma para un nombre en español o inglés, o null si no existe. */
        public static Shape parse(String input) {
            return switch (input.toLowerCase(Locale.ROOT)) {
                case "esfera", "sphere" -> SPHERE;
                case "cilindro", "cylinder" -> CYLINDER;
                case "cubo", "cube" -> CUBE;
                default -> null;
            };
        }
    }

    /** Configuración de la brocha de un jugador. */
    public record Settings(String blockId, Shape shape, int radius) {
    }

    public static void setSettings(String player, Settings settings) {
        SETTINGS.put(player, settings);
    }

    public static Optional<Settings> getSettings(String player) {
        return Optional.ofNullable(SETTINGS.get(player));
    }

    public static Item createTool() {
        Item item = Item.get(ITEM_ID);
        item.setCustomName(NAME);
        return item;
    }

    public static boolean isTool(Item item) {
        return item != null && !item.isNull()
                && ITEM_ID.equals(item.getId())
                && item.hasCustomName()
                && NAME.equals(item.getCustomName());
    }

    /**
     * Aplica la brocha centrada en (cx, cy, cz).
     *
     * @return la operación, para poder deshacerla
     */
    public static Edit apply(Level level, int cx, int cy, int cz, Settings settings, Block template) {
        int r = settings.radius();
        long side = 2L * r + 1;
        if (side * side * side > RegionEditor.MAX_VOLUME) {
            throw new IllegalArgumentException("La brocha de radio " + r + " supera el máximo de "
                    + RegionEditor.MAX_VOLUME + " bloques.");
        }
        List<RegionEditor.Change> log = new ArrayList<>();
        long scanned = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (!inside(settings.shape(), r, dx, dy, dz)) {
                        continue;
                    }
                    scanned++;
                    RegionEditor.Change c = RegionEditor.placeAt(level, cx + dx, cy + dy, cz + dz, template);
                    if (c != null) {
                        log.add(c);
                    }
                }
            }
        }
        return new Edit(level, scanned, log);
    }

    static boolean inside(Shape shape, int r, int dx, int dy, int dz) {
        return switch (shape) {
            case SPHERE -> dx * dx + dy * dy + dz * dz <= r * r;
            case CYLINDER -> dx * dx + dz * dz <= r * r && Math.abs(dy) <= r;
            case CUBE -> true;
        };
    }
}
