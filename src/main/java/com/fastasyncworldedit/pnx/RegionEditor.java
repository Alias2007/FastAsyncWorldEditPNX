package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.Selections.Region;
import org.powernukkitx.block.Block;
import org.powernukkitx.block.BlockUnknown;
import org.powernukkitx.level.Level;
import org.powernukkitx.registry.Registries;

import java.util.ArrayList;
import java.util.List;

/**
 * Operaciones sobre regiones. Cada operación devuelve un {@link Edit} con los bloques
 * originales, para poder deshacerla con //undo.
 */
public final class RegionEditor {

    /** Límite de bloques por operación para no bloquear el hilo principal. */
    public static final long MAX_VOLUME = 1_000_000L;

    /** Bloque que usa //fixblock si no indicas uno. */
    public static final String DEFAULT_FIX_BLOCK = "minecraft:stone";

    public static final String AIR = "minecraft:air";

    private RegionEditor() {
    }

    /** Un bloque cambiado y su contenido anterior (null si no se pudo leer). */
    public record Change(int x, int y, int z, Block before) {
    }

    /** Resultado de una operación: nivel, volumen revisado y cambios hechos. */
    public record Edit(Level level, long scanned, List<Change> changes) {
        public int changed() {
            return changes.size();
        }
    }

    /**
     * Resuelve un id de bloque (con o sin "minecraft:") solo si está registrado.
     *
     * @return el bloque, o null si el id no existe en el registro de PNX
     */
    public static Block resolve(String input) {
        String canonical = canonicalId(input);
        if (canonical == null) {
            return null;
        }
        return Block.get(canonical);
    }

    /** @return el id canónico registrado en PNX, o null si no existe. */
    public static String canonicalId(String input) {
        String id = input.contains(":") ? input : "minecraft:" + input;
        return Registries.BLOCK.findRegisteredIdentifier(id);
    }

    public static Edit fill(Region region, Block template) {
        checkVolume(region);
        Level level = region.level();
        List<Change> log = new ArrayList<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    place(level, log, x, y, z, template);
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /**
     * Reemplaza los bloques cuyo id no está registrado en PNX, o que se leen como BlockUnknown
     * o lanzan excepción al leerlos.
     */
    public static Edit fixBroken(Region region, Block replacement) {
        checkVolume(region);
        Level level = region.level();
        List<Change> log = new ArrayList<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    if (isBroken(read(level, x, y, z))) {
                        place(level, log, x, y, z, replacement);
                    }
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /** Reemplaza las celdas que cumplen la máscara por un bloque elegido del patrón. */
    public static Edit replaceWith(Region region, Replace.Mask mask, Replace.BlockPattern pattern) {
        checkVolume(region);
        Level level = region.level();
        List<Change> log = new ArrayList<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    if (mask.matches(read(level, x, y, z))) {
                        place(level, log, x, y, z, pattern.pick());
                    }
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /** Pone bloques en las caras laterales de la región (todas las alturas), sin tocar suelo ni techo. */
    public static Edit walls(Region region, Block template) {
        checkVolume(region);
        Level level = region.level();
        List<Change> log = new ArrayList<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    boolean side = x == region.minX() || x == region.maxX() || z == region.minZ() || z == region.maxZ();
                    if (side) {
                        place(level, log, x, y, z, template);
                    }
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /** Pone bloques en todas las caras de la región: laterales, techo y suelo. */
    public static Edit faces(Region region, Block template) {
        checkVolume(region);
        Level level = region.level();
        List<Change> log = new ArrayList<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    boolean edge = x == region.minX() || x == region.maxX()
                            || y == region.minY() || y == region.maxY()
                            || z == region.minZ() || z == region.maxZ();
                    if (edge) {
                        place(level, log, x, y, z, template);
                    }
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /**
     * Puntos enteros de una línea 3D entre dos puntos, con los extremos incluidos. El eje más largo avanza de
     * uno en uno, así que no hay huecos ni repeticiones.
     *
     * @throws IllegalArgumentException si la línea es demasiado larga
     */
    public static List<int[]> linePoints(int x1, int y1, int z1, int x2, int y2, int z2) {
        int dx = x2 - x1;
        int dy = y2 - y1;
        int dz = z2 - z1;
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        if (steps + 1L > MAX_VOLUME) {
            throw new IllegalArgumentException("La línea es demasiado larga (máximo " + MAX_VOLUME + " bloques).");
        }
        List<int[]> out = new ArrayList<>();
        if (steps == 0) {
            out.add(new int[]{x1, y1, z1});
            return out;
        }
        for (int i = 0; i <= steps; i++) {
            out.add(new int[]{
                    x1 + (int) Math.round((double) dx * i / steps),
                    y1 + (int) Math.round((double) dy * i / steps),
                    z1 + (int) Math.round((double) dz * i / steps)
            });
        }
        return out;
    }

    /** Dibuja una línea de bloques entre dos puntos. */
    public static Edit line(Level level, int x1, int y1, int z1, int x2, int y2, int z2, Block template) {
        List<int[]> points = linePoints(x1, y1, z1, x2, y2, z2);
        List<Change> log = new ArrayList<>();
        for (int[] p : points) {
            place(level, log, p[0], p[1], p[2], template);
        }
        return new Edit(level, points.size(), log);
    }

    /** Vacía el interior de la región y deja solo la capa exterior. */
    public static Edit hollow(Region region, Block air) {
        checkVolume(region);
        Level level = region.level();
        List<Change> log = new ArrayList<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    boolean edge = x == region.minX() || x == region.maxX()
                            || y == region.minY() || y == region.maxY()
                            || z == region.minZ() || z == region.maxZ();
                    if (!edge) {
                        place(level, log, x, y, z, air);
                    }
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /** Refleja la región en el eje indicado ('x', 'y' o 'z'). Las celdas ilegibles no se tocan. */
    public static Edit flip(Region region, char axis) {
        checkVolume(region);
        Level level = region.level();
        Clipboard.Clip snapshot = Clipboard.copy(region, region.minX(), region.minY(), region.minZ());
        Block[] src = snapshot.blocks();
        int sx = snapshot.sizeX();
        int sy = snapshot.sizeY();
        int sz = snapshot.sizeZ();
        List<Change> log = new ArrayList<>();
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    int fx = axis == 'x' ? sx - 1 - x : x;
                    int fy = axis == 'y' ? sy - 1 - y : y;
                    int fz = axis == 'z' ? sz - 1 - z : z;
                    Block b = src[(fx * sy + fy) * sz + fz];
                    if (b == null) {
                        continue;
                    }
                    Change c = placeAt(level, region.minX() + x, region.minY() + y, region.minZ() + z, b);
                    if (c != null) {
                        log.add(c);
                    }
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /** Cuenta los bloques con id canónico {@code id} dentro de la región. */
    public static long count(Region region, String id) {
        checkVolume(region);
        Level level = region.level();
        long total = 0;
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    Block current = read(level, x, y, z);
                    if (current != null && !(current instanceof BlockUnknown) && id.equals(current.getId())) {
                        total++;
                    }
                }
            }
        }
        return total;
    }

    /**
     * Para cada columna de la región: la superficie (bloque no-aire más alto) recibe {@code top},
     * los 3 bloques de debajo {@code layer}, y lo que queda debajo {@code deep}. Solo cambia lo que está
     * a la altura de la superficie o por debajo, dentro de la región.
     */
    public static Edit naturalize(Region region, Block top, Block layer, Block deep) {
        checkVolume(region);
        Level level = region.level();
        List<Change> log = new ArrayList<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                int surface = Integer.MIN_VALUE;
                for (int y = region.maxY(); y >= region.minY(); y--) {
                    Block b = read(level, x, y, z);
                    if (b != null && !isAir(b)) {
                        surface = y;
                        break;
                    }
                }
                if (surface == Integer.MIN_VALUE) {
                    continue;
                }
                for (int y = region.minY(); y <= surface; y++) {
                    Block template = y == surface ? top : (y >= surface - 3 ? layer : deep);
                    place(level, log, x, y, z, template);
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /**
     * Rellena los huecos de aire bajo la superficie en un cilindro de radio {@code radius} alrededor de
     * (cx, cy, cz). En cada columna baja desde cy hasta {@code depth} bloques, y se detiene al
     * encontrar un bloque sólido.
     */
    public static Edit fillHoles(Level level, int cx, int cy, int cz, int radius, int depth, Block template) {
        long side = 2L * radius + 1;
        if (side * side * depth > MAX_VOLUME) {
            throw new IllegalArgumentException("El relleno supera el máximo de " + MAX_VOLUME + " bloques.");
        }
        List<Change> log = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }
                for (int i = 0; i < depth; i++) {
                    int y = cy - i;
                    Block b = read(level, cx + dx, y, cz + dz);
                    if (b == null || !isAir(b)) {
                        break;
                    }
                    place(level, log, cx + dx, y, cz + dz, template);
                }
            }
        }
        return new Edit(level, side * side * depth, log);
    }

    /** Convierte en {@code grass} la tierra que tiene aire encima, dentro de la región. */
    public static Edit green(Region region, Block grass, Block dirt) {
        checkVolume(region);
        Level level = region.level();
        List<Change> log = new ArrayList<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    Block here = read(level, x, y, z);
                    if (here == null || !dirt.getId().equals(here.getId())) {
                        continue;
                    }
                    Block above = read(level, x, y + 1, z);
                    if (above != null && isAir(above)) {
                        place(level, log, x, y, z, grass);
                    }
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /**
     * Cuenta los bloques de la región por id, de más a menos frecuente.
     * Las celdas ilegibles se cuentan como "(ilegible)".
     */
    public static java.util.LinkedHashMap<String, Long> distribution(Region region) {
        checkVolume(region);
        Level level = region.level();
        java.util.Map<String, Long> counts = new java.util.HashMap<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    Block b = read(level, x, y, z);
                    String key = b == null || b instanceof BlockUnknown ? "(ilegible)" : b.getId();
                    counts.merge(key, 1L, Long::sum);
                }
            }
        }
        java.util.LinkedHashMap<String, Long> sorted = new java.util.LinkedHashMap<>();
        counts.entrySet().stream()
                .sorted(java.util.Map.Entry.<String, Long>comparingByValue().reversed()
                        .thenComparing(java.util.Map.Entry.comparingByKey()))
                .forEach(e -> sorted.put(e.getKey(), e.getValue()));
        return sorted;
    }

    /** Borra {@code layers} capas de bloques justo encima de la región (solo sus columnas). */
    public static Edit removeAbove(Region region, int layers, Block air) {
        Region target = new Region(region.level(), region.minX(), region.maxY() + 1, region.minZ(),
                region.maxX(), region.maxY() + layers, region.maxZ());
        return fill(target, air);
    }

    /** Borra {@code layers} capas de bloques justo debajo de la región (solo sus columnas). */
    public static Edit removeBelow(Region region, int layers, Block air) {
        Region target = new Region(region.level(), region.minX(), region.minY() - layers, region.minZ(),
                region.maxX(), region.minY() - 1, region.maxZ());
        return fill(target, air);
    }

    /**
     * Restaura los bloques anteriores de una operación y devuelve la operación inversa
     * (con lo que había antes de restaurar), para poder rehacerla.
     */
    public static Edit restore(Edit edit) {
        List<Change> changes = edit.changes();
        Level level = edit.level();
        Block[] current = new Block[changes.size()];
        for (int i = 0; i < changes.size(); i++) {
            Change c = changes.get(i);
            Block b = read(level, c.x(), c.y(), c.z());
            current[i] = b == null ? null : b.clone();
        }
        List<Change> inverse = new ArrayList<>(changes.size());
        for (int i = 0; i < changes.size(); i++) {
            Change c = changes.get(i);
            inverse.add(new Change(c.x(), c.y(), c.z(), current[i]));
        }
        for (int i = changes.size() - 1; i >= 0; i--) {
            Change c = changes.get(i);
            if (c.before() == null) {
                continue;
            }
            try {
                level.setBlock(c.x(), c.y(), c.z(), c.before().clone(), true, false);
            } catch (RuntimeException ignored) {
                // Un bloque que no se puede restaurar no detiene el resto.
            }
        }
        return new Edit(level, edit.scanned(), inverse);
    }

    /** Mueve el contenido de la región {@code (dx, dy, dz)} bloques y deja {@code air} donde estaba. */
    public static Edit move(Region region, int dx, int dy, int dz, Block air) {
        checkVolume(region);
        Clipboard.Clip clip = Clipboard.copy(region, region.minX(), region.minY(), region.minZ());
        Edit cleared = fill(region, air);
        Edit pasted = Clipboard.paste(clip, region.level(),
                region.minX() + dx, region.minY() + dy, region.minZ() + dz);
        List<Change> all = new ArrayList<>(cleared.changes());
        all.addAll(pasted.changes());
        return new Edit(region.level(), region.volume(), all);
    }

    /** Repite la región {@code count} veces en la dirección (dx, dy, dz), pegada una junto a otra. */
    public static Edit stack(Region region, int dx, int dy, int dz, int count) {
        checkVolume(region);
        Clipboard.Clip clip = Clipboard.copy(region, region.minX(), region.minY(), region.minZ());
        long total = clip.volume() * count;
        if (total > MAX_VOLUME) {
            throw new IllegalArgumentException("El apilado produciría " + total + " bloques; el máximo es "
                    + MAX_VOLUME + ".");
        }
        List<Change> all = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            Edit step = Clipboard.paste(clip, region.level(),
                    region.minX() + dx * clip.sizeX() * i,
                    region.minY() + dy * clip.sizeY() * i,
                    region.minZ() + dz * clip.sizeZ() * i);
            all.addAll(step.changes());
        }
        return new Edit(region.level(), total, all);
    }

    /** Pone {@code block} encima del bloque no-aire más alto de cada columna, si el hueco está libre. */
    public static Edit overlay(Region region, Block block) {
        checkVolume(region);
        Level level = region.level();
        List<Change> log = new ArrayList<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                for (int y = region.maxY(); y >= region.minY(); y--) {
                    Block top = read(level, x, y, z);
                    if (top == null || isAir(top)) {
                        continue;
                    }
                    Block above = read(level, x, y + 1, z);
                    if (above != null && isAir(above)) {
                        place(level, log, x, y + 1, z, block);
                    }
                    break;
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    private static boolean isAir(Block block) {
        return RegionEditor.AIR.equals(block.getId());
    }

    private static Block read(Level level, int x, int y, int z) {
        try {
            return level.getBlock(x, y, z);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean isBroken(Block block) {
        if (block == null || block instanceof BlockUnknown) {
            return true;
        }
        try {
            return Registries.BLOCK.findRegisteredIdentifier(block.getId()) == null;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static void place(Level level, List<Change> log, int x, int y, int z, Block template) {
        Change c = placeAt(level, x, y, z, template);
        if (c != null) {
            log.add(c);
        }
    }

    /**
     * Coloca un bloque y devuelve el cambio para poder deshacerlo.
     *
     * @return el cambio, o null si no se pudo escribir
     */
    public static Change placeAt(Level level, int x, int y, int z, Block template) {
        try {
            Block before = read(level, x, y, z);
            Block snapshot = before == null ? null : before.clone();
            if (level.setBlock(x, y, z, template.clone(), true, false)) {
                return new Change(x, y, z, snapshot);
            }
        } catch (RuntimeException ignored) {
            // Un bloque que no se puede escribir se omite.
        }
        return null;
    }

    /** Coloca un bloque en una sola posición (por ejemplo, una plataforma de //up -g) como edición deshacible. */
    public static Edit platformAt(Level level, int x, int y, int z, Block template) {
        List<Change> log = new ArrayList<>();
        place(level, log, x, y, z, template);
        return new Edit(level, 1, log);
    }

    private static void checkVolume(Region region) {
        if (region.volume() > MAX_VOLUME) {
            throw new IllegalArgumentException(
                    "La selección tiene " + region.volume() + " bloques; el máximo es " + MAX_VOLUME + ".");
        }
    }
}
