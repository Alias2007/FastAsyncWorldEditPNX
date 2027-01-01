package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.Selections.Region;
import com.fastasyncworldedit.pnx.platform.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Operaciones sobre regiones. Cada operación devuelve un {@link Edit} con los bloques
 * originales, para poder deshacerla con //undo.
 */
public final class RegionEditor {

    /** Límite de bloques por operación para no bloquear el hilo principal. */
    public static final long MAX_VOLUME = 1_000_000L;

    /** Radio máximo del cilindro creado por //cyl. */
    public static final int CYLINDER_MAX_RADIUS = 120;

    /** Altura máxima admitida por //cyl; el volumen efectivo también tiene un límite. */
    public static final int CYLINDER_MAX_HEIGHT = 384;

    /**
     * Máximo de bloques que //copy y //cut pueden copiar al portapapeles. El portapapeles guarda una celda por
     * bloque (1 a 4 bytes), así que este límite es el que de verdad consume RAM; el copy corre en el hilo principal.
     */
    public static final long COPY_MAX_VOLUME = 500_000_000L;

    /** Máximo de repeticiones permitidas por //stack. */
    public static final int STACK_MAX_COUNT = Integer.MAX_VALUE;

    /**
     * Techo configurado para //stack: 100T (100.000.000.000.000 celdas).
     * La capacidad real sigue dependiendo de los límites del mundo y del almacenamiento
     * disponible para guardar el historial de //undo.
     */
    public static final long STACK_MAX_VOLUME = 100_000_000_000_000L;

    /** Tope de la selección base de //stack, que se copia completa en memoria. */
    public static final long STACK_BASE_MAX_VOLUME = 1_000_000_000_000L;

    /**
     * Límite de bloques para las operaciones por lotes (//set, //replace, //walls, //faces, //undo, //redo).
     * Se reparten entre ticks y se pueden cancelar con //cancel.
     */
    public static final long BATCH_MAX_VOLUME = 10_000_000_000_000L;

    /**
     * Límite de bloques de un esquema cargado con //schem y de su pegada con //paste (por lotes).
     * Cargar un esquema grande necesita mucha memoria RAM, porque el esquema entero se guarda en el portapapeles.
     */
    public static final long SCHEM_MAX_VOLUME = 500_000_000L;

    /** Bloque que usa //fixblock si no indicas uno. */
    public static final String DEFAULT_FIX_BLOCK = "minecraft:cobblestone";

    public static final String AIR = "minecraft:air";

    private RegionEditor() {
    }

    /** Un bloque cambiado, su capa y su contenido anterior (null si no se pudo leer). */
    public record Change(int x, int y, int z, int layer, Blk before) {
        public Change(int x, int y, int z, Blk before) {
            this(x, y, z, 0, before);
        }
    }

    /** Resultado de una operación: nivel, volumen revisado y cambios hechos. */
    /**
     * Resultado de una operación: {@code scanned} posiciones revisadas, {@code changes} cambios deshacibles y
     * {@code failed} posiciones que no se pudieron escribir (fuera de la altura del mundo o con error).
     */
    public record Edit(World level, long scanned, ChangeLog changes, long failed) {
        public Edit(World level, long scanned, ChangeLog changes) {
            this(level, scanned, changes, 0L);
        }

        public long changed() {
            return changes.count();
        }
    }

    /**
     * Resuelve un id de bloque (con o sin "minecraft:") solo si está registrado.
     *
     * @return el bloque, o null si el id no existe en el registro de PNX
     */
    public static Blk resolve(String input) {
        String text = input == null ? "" : input.trim();
        // Id numérico con metadato pre-1.13, como 0:0 o 1:5.
        if (text.matches("-?\\d+:\\d+")) {
            String[] parts = text.split(":");
            try {
                return resolveLegacy(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        // Nombre con estados, como oak_stairs[facing=east,half=top]: la orientación se traduce al metadato del servidor.
        int open = text.indexOf('[');
        String canonical = canonicalId(open < 0 ? text : text.substring(0, open));
        if (canonical == null) {
            return null;
        }
        Map<String, String> states = open < 0 ? Map.of() : LegacyNames.stateMap(text);
        return Platform.host().blocks().getState(canonical, states, 0);
    }

    /**
     * Bloque con la orientación de sus estados Java (escalera, puerta, cartel, pistón...), si el servidor la
     * traduce. Null si el nombre no tiene estados de orientación: en ese caso se usa la tabla pre-1.13.
     */
    static Blk resolveOriented(String text) {
        int open = text.indexOf('[');
        if (open < 0) {
            return null;
        }
        Map<String, String> states = LegacyNames.stateMap(text);
        String name = text.substring(0, open);
        String canonical = canonicalId(name);
        if (canonical == null) {
            // Si el registro no conoce el nombre (p. ej. el cráneo de esqueleto), la traducción usa el nombre Java.
            canonical = "minecraft:" + name.replace("minecraft:", "").trim();
        }
        Blocks blocks = Platform.host().blocks();
        if (!blocks.hasOrientation(canonical, states)) {
            return null;
        }
        return blocks.getState(canonical, states, 0);
    }

    /** Bloque Java pre-1.13 por id y metadato, si el servidor tiene equivalencia directa. Null si no. */
    public static Blk resolveLegacy(int id, int metadata) {
        return Platform.host().blocks().legacy(id, metadata);
    }

    /** @return el id canónico registrado en PNX, o null si no existe. */
    public static String canonicalId(String input) {
        return Platform.host().blocks().canonicalId(input);
    }

    public static Edit fill(Region region, Blk template) {
        checkVolume(region);
        World level = region.level();
        ChangeLog log = new ChangeLog();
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
    public static Edit fixBroken(Region region, Blk explicit, Blk fallback, boolean treeOnly) {
        checkVolume(region);
        return runSync(BatchJob.fixBroken(region, explicit, fallback, treeOnly));
    }

    /** Reemplaza las celdas que cumplen la máscara por un bloque elegido del patrón. */
    public static Edit replaceWith(Region region, Replace.Mask mask, Replace.BlockPattern pattern) {
        checkVolume(region);
        World level = region.level();
        ChangeLog log = new ChangeLog();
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
    public static Edit walls(Region region, Blk template) {
        checkVolume(region);
        World level = region.level();
        ChangeLog log = new ChangeLog();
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
    public static Edit faces(Region region, Blk template) {
        checkVolume(region);
        World level = region.level();
        ChangeLog log = new ChangeLog();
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

    /**
     * Pone una capa de nieve sobre la superficie de un cubo alrededor de (cx, cy, cz). En cada columna busca el
     * bloque más alto sólido con aire encima y pone la capa allí. Los líquidos no reciben nieve.
     *
     * @throws IllegalArgumentException si el cubo es demasiado grande
     */
    public static Edit snow(World level, int cx, int cy, int cz, int radius, Blk snowLayer) {
        long volume = (long) (2 * radius + 1) * (2 * radius + 1) * (2 * radius + 1);
        if (volume > MAX_VOLUME) {
            throw new IllegalArgumentException("El cubo es demasiado grande (máximo " + MAX_VOLUME + " bloques).");
        }
        ChangeLog log = new ChangeLog();
        for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
                for (int y = cy + radius; y >= cy - radius; y--) {
                    Blk block = read(level, x, y, z);
                    if (block == null || isAir(block)) {
                        continue;
                    }
                    String id = block.id();
                    boolean liquid = id.contains("water") || id.contains("lava");
                    if (!liquid) {
                        place(level, log, x, y + 1, z, snowLayer);
                    }
                    break;
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /**
     * Suaviza la superficie de la región. Promedia la altura de cada columna con sus vecinos (3x3) durante
     * {@code iterations} pasadas. Las columnas que suben reciben el bloque superior que tenían, o {@code fill}
     * si no tenían ninguno; las que bajan se vacían con {@code air}.
     */
    public static Edit smooth(Region region, int iterations, Blk fill, Blk air) {
        checkVolume(region);
        World level = region.level();
        int sx = region.maxX() - region.minX() + 1;
        int sz = region.maxZ() - region.minZ() + 1;
        int minY = region.minY();
        int maxY = region.maxY();

        int[][] original = new int[sx][sz];
        Blk[][] topBlock = new Blk[sx][sz];
        for (int x = 0; x < sx; x++) {
            for (int z = 0; z < sz; z++) {
                int height = minY - 1;
                for (int y = maxY; y >= minY; y--) {
                    Blk b = read(level, region.minX() + x, y, region.minZ() + z);
                    if (b != null && !isAir(b)) {
                        height = y;
                        topBlock[x][z] = b;
                        break;
                    }
                }
                original[x][z] = height;
            }
        }

        int[][] heights = new int[sx][sz];
        for (int x = 0; x < sx; x++) {
            heights[x] = original[x].clone();
        }
        for (int pass = 0; pass < iterations; pass++) {
            int[][] next = new int[sx][sz];
            for (int x = 0; x < sx; x++) {
                for (int z = 0; z < sz; z++) {
                    int sum = 0;
                    int count = 0;
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            int nx = x + dx;
                            int nz = z + dz;
                            if (nx >= 0 && nx < sx && nz >= 0 && nz < sz) {
                                sum += heights[nx][nz];
                                count++;
                            }
                        }
                    }
                    int avg = (int) Math.round((double) sum / count);
                    next[x][z] = Math.max(minY - 1, Math.min(maxY, avg));
                }
            }
            heights = next;
        }

        ChangeLog log = new ChangeLog();
        for (int x = 0; x < sx; x++) {
            for (int z = 0; z < sz; z++) {
                int wx = region.minX() + x;
                int wz = region.minZ() + z;
                int old = original[x][z];
                int nh = heights[x][z];
                if (nh > old) {
                    Blk surface = topBlock[x][z] != null ? topBlock[x][z] : fill;
                    for (int y = old + 1; y <= nh; y++) {
                        place(level, log, wx, y, wz, surface);
                    }
                } else if (nh < old) {
                    for (int y = nh + 1; y <= old; y++) {
                        place(level, log, wx, y, wz, air);
                    }
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /**
     * Construye una pirámide sólida con la base en la capa cy, centrada en (cx, cz). Cada capa es un cuadrado
     * de lado impar, y la capa de arriba tiene un solo bloque.
     *
     * @throws IllegalArgumentException si la pirámide es demasiado grande
     */
    public static Edit pyramid(World level, int cx, int cy, int cz, int size, Blk template) {
        long volume = 0;
        for (int layer = 0; layer < size; layer++) {
            long side = 2L * (size - layer) - 1;
            volume += side * side;
        }
        if (volume > MAX_VOLUME) {
            throw new IllegalArgumentException("La pirámide es demasiado grande (máximo " + MAX_VOLUME + " bloques).");
        }
        ChangeLog log = new ChangeLog();
        for (int layer = 0; layer < size; layer++) {
            int half = size - 1 - layer;
            for (int x = cx - half; x <= cx + half; x++) {
                for (int z = cz - half; z <= cz + half; z++) {
                    place(level, log, x, cy + layer, z, template);
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /**
     * Cono sólido con la base en la capa cy, centrado en (cx, cz). El radio de cada capa baja de forma lineal
     * desde {@code radius} hasta casi cero en la cima.
     *
     * @throws IllegalArgumentException si el cono es demasiado grande
     */
    public static Edit cone(World level, int cx, int cy, int cz, int radius, int height, Blk template) {
        long volume = (long) (2 * radius + 1) * (2 * radius + 1) * height;
        if (volume > MAX_VOLUME) {
            throw new IllegalArgumentException("El cono es demasiado grande (máximo " + MAX_VOLUME + " bloques).");
        }
        ChangeLog log = new ChangeLog();
        for (int layer = 0; layer < height; layer++) {
            int rl = (int) Math.round((double) radius * (height - layer) / height);
            int limit = rl * rl + rl;
            for (int dx = -rl; dx <= rl; dx++) {
                for (int dz = -rl; dz <= rl; dz++) {
                    if (dx * dx + dz * dz <= limit) {
                        place(level, log, cx + dx, cy + layer, cz + dz, template);
                    }
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /**
     * Forma hueca: solo la cáscara de la forma indicada (esfera o cilindro), alrededor de (cx, cy, cz).
     * La cáscara es la forma de radio {@code radius} menos la forma de radio {@code radius - 1}.
     *
     * @throws IllegalArgumentException si la forma es demasiado grande
     */
    public static Edit hollowShape(World level, int cx, int cy, int cz, Brush.Shape shape, int radius,
            Blk template) {
        long volume = (long) (2 * radius + 1) * (2 * radius + 1) * (2 * radius + 1);
        if (volume > MAX_VOLUME) {
            throw new IllegalArgumentException("La forma es demasiado grande (máximo " + MAX_VOLUME + " bloques).");
        }
        ChangeLog log = new ChangeLog();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Brush.inside(shape, radius, dx, dy, dz)
                            && !Brush.inside(shape, radius - 1, dx, dy, dz)) {
                        place(level, log, cx + dx, cy + dy, cz + dz, template);
                    }
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /**
     * Contorno de aristas de la región: pone bloques donde al menos dos coordenadas están en el borde. Así quedan
     * los 12 bordes de la caja y sus 8 esquinas, sin tocar las caras.
     */
    public static Edit outline(Region region, Blk template) {
        checkVolume(region);
        World level = region.level();
        ChangeLog log = new ChangeLog();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    int borders = (x == region.minX() || x == region.maxX() ? 1 : 0)
                            + (y == region.minY() || y == region.maxY() ? 1 : 0)
                            + (z == region.minZ() || z == region.maxZ() ? 1 : 0);
                    if (borders >= 2) {
                        place(level, log, x, y, z, template);
                    }
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /**
     * Toro (dona) horizontal centrado en (cx, cy, cz): el anillo tiene radio mayor {@code majorR} (del centro
     * al tubo) y radio menor {@code minorR} (el grosor del tubo).
     *
     * @throws IllegalArgumentException si el toro es demasiado grande
     */
    public static Edit torus(World level, int cx, int cy, int cz, int majorR, int minorR, Blk template) {
        int reach = majorR + minorR;
        long volume = (long) (2 * reach + 1) * (2 * reach + 1) * (2 * minorR + 1);
        if (volume > MAX_VOLUME) {
            throw new IllegalArgumentException("El toro es demasiado grande (máximo " + MAX_VOLUME + " bloques).");
        }
        ChangeLog log = new ChangeLog();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double ring = Math.sqrt((double) dx * dx + (double) dz * dz) - majorR;
                for (int dy = -minorR; dy <= minorR; dy++) {
                    if (ring * ring + (double) dy * dy <= (double) minorR * minorR) {
                        place(level, log, cx + dx, cy + dy, cz + dz, template);
                    }
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /** Lado del cubo de radio r: 2r+1. Comprueba que el volumen no supere MAX_VOLUME. */
    private static long checkedCubeVolume(int radius, String what) {
        long side = 2L * radius + 1;
        long volume = side * side * side;
        if (volume > MAX_VOLUME) {
            throw new IllegalArgumentException(what + " es demasiado grande (máximo " + MAX_VOLUME + " bloques).");
        }
        return volume;
    }

    /** Cubo sólido de lado 2r+1 centrado en (cx, cy, cz). */
    public static Edit cube(World level, int cx, int cy, int cz, int radius, Blk template) {
        long volume = checkedCubeVolume(radius, "El cubo");
        ChangeLog log = new ChangeLog();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    place(level, log, cx + dx, cy + dy, cz + dz, template);
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /** Cubo hueco: solo la cáscara exterior del cubo de radio r. */
    public static Edit hollowCube(World level, int cx, int cy, int cz, int radius, Blk template) {
        long volume = checkedCubeVolume(radius, "El cubo");
        ChangeLog log = new ChangeLog();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) == radius) {
                        place(level, log, cx + dx, cy + dy, cz + dz, template);
                    }
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /** Media esfera sólida por encima de (cx, cy, cz): la mitad con dy >= 0. */
    public static Edit dome(World level, int cx, int cy, int cz, int radius, Blk template) {
        long volume = checkedCubeVolume(radius, "La cúpula");
        ChangeLog log = new ChangeLog();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = 0; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz <= radius * radius) {
                        place(level, log, cx + dx, cy + dy, cz + dz, template);
                    }
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /** Anillo plano en la capa cy: entre radio r y radio r - grosor. */
    public static Edit ring(World level, int cx, int cy, int cz, int radius, int thickness, Blk template) {
        long volume = checkedCubeVolume(radius, "El anillo");
        int inner = (radius - thickness) * (radius - thickness);
        ChangeLog log = new ChangeLog();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 <= radius * radius && (radius - thickness < 0 || d2 > inner)) {
                    place(level, log, cx + dx, cy, cz + dz, template);
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /** Pirámide hueca: solo el perímetro de cada capa, sin base ni relleno. */
    public static Edit hollowPyramid(World level, int cx, int cy, int cz, int size, Blk template) {
        long volume = 0;
        for (int layer = 0; layer < size; layer++) {
            long side = 2L * (size - layer) - 1;
            volume += side * side;
        }
        if (volume > MAX_VOLUME) {
            throw new IllegalArgumentException("La pirámide es demasiado grande (máximo " + MAX_VOLUME + " bloques).");
        }
        ChangeLog log = new ChangeLog();
        for (int layer = 0; layer < size; layer++) {
            int half = size - 1 - layer;
            for (int x = cx - half; x <= cx + half; x++) {
                for (int z = cz - half; z <= cz + half; z++) {
                    if (Math.abs(x - cx) == half || Math.abs(z - cz) == half) {
                        place(level, log, x, cy + layer, z, template);
                    }
                }
            }
        }
        return new Edit(level, volume, log);
    }

    /** Dibuja una línea de bloques entre dos puntos. */
    public static Edit line(World level, int x1, int y1, int z1, int x2, int y2, int z2, Blk template) {
        List<int[]> points = linePoints(x1, y1, z1, x2, y2, z2);
        ChangeLog log = new ChangeLog();
        for (int[] p : points) {
            place(level, log, p[0], p[1], p[2], template);
        }
        return new Edit(level, points.size(), log);
    }

    /** Vacía el interior de la región y deja solo la capa exterior. */
    public static Edit hollow(Region region, Blk air) {
        checkVolume(region);
        World level = region.level();
        ChangeLog log = new ChangeLog();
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
        World level = region.level();
        Clipboard.Clip snapshot = Clipboard.copy(region, region.minX(), region.minY(), region.minZ());
        int sx = snapshot.sizeX();
        int sy = snapshot.sizeY();
        int sz = snapshot.sizeZ();
        ChangeLog log = new ChangeLog();
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    int fx = axis == 'x' ? sx - 1 - x : x;
                    int fy = axis == 'y' ? sy - 1 - y : y;
                    int fz = axis == 'z' ? sz - 1 - z : z;
                    Blk b = snapshot.blockAt((fx * sy + fy) * sz + fz);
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
        World level = region.level();
        long total = 0;
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    Blk current = read(level, x, y, z);
                    if (current != null && !current.unknown() && id.equals(current.id())) {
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
    public static Edit naturalize(Region region, Blk top, Blk layer, Blk deep) {
        checkVolume(region);
        World level = region.level();
        ChangeLog log = new ChangeLog();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                int surface = Integer.MIN_VALUE;
                for (int y = region.maxY(); y >= region.minY(); y--) {
                    Blk b = read(level, x, y, z);
                    if (b != null && !isAir(b)) {
                        surface = y;
                        break;
                    }
                }
                if (surface == Integer.MIN_VALUE) {
                    continue;
                }
                for (int y = region.minY(); y <= surface; y++) {
                    Blk template = y == surface ? top : (y >= surface - 3 ? layer : deep);
                    place(level, log, x, y, z, template);
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    /** Calcula la altura máxima segura de //cyl para un radio determinado. */
    public static int maxCylinderHeight(int radius) {
        if (radius < 1 || radius > CYLINDER_MAX_RADIUS) {
            throw new IllegalArgumentException("El radio debe estar entre 1 y " + CYLINDER_MAX_RADIUS + ".");
        }
        long radiusSquared = (long) radius * radius;
        long columns = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if ((long) dx * dx + (long) dz * dz <= radiusSquared) {
                    columns++;
                }
            }
        }
        return (int) Math.min(CYLINDER_MAX_HEIGHT, MAX_VOLUME / columns);
    }

    /**
     * Crea un cilindro vertical cuyo borde superior comienza en la posición del jugador
     * y se extiende hacia arriba. Cada columna circular se rellena con el bloque indicado;
     * usando aire se vacían los bloques desde tu posición hacia arriba. La operación queda registrada para //undo.
     */
    public static Edit cylinderUp(World level, int cx, int topY, int cz, int radius, int height, Blk template) {
        if (radius < 1 || radius > CYLINDER_MAX_RADIUS) {
            throw new IllegalArgumentException("El radio debe estar entre 1 y " + CYLINDER_MAX_RADIUS + ".");
        }
        if (height < 1 || height > CYLINDER_MAX_HEIGHT) {
            throw new IllegalArgumentException("La altura debe estar entre 1 y " + CYLINDER_MAX_HEIGHT + ".");
        }
        if (template == null) {
            throw new IllegalArgumentException("El bloque no es válido.");
        }

        long radiusSquared = (long) radius * radius;
        long columns = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if ((long) dx * dx + (long) dz * dz <= radiusSquared) {
                    columns++;
                }
            }
        }
        long volume = columns * height;
        if (volume > MAX_VOLUME) {
            throw new IllegalArgumentException("El cilindro revisaría " + String.format("%,d", volume)
                    + " posiciones; el máximo es " + String.format("%,d", MAX_VOLUME)
                    + ". Reduce el radio o la altura.");
        }

        ChangeLog log = new ChangeLog();
        long[] failed = {0L};
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if ((long) dx * dx + (long) dz * dz > radiusSquared) {
                    continue;
                }
                for (int depth = 0; depth < height; depth++) {
                    int y = topY + depth;
                    Change change = placeAt(level, cx + dx, y, cz + dz, template, failed);
                    if (change != null) {
                        log.add(change);
                    }
                }
            }
        }
        return new Edit(level, volume, log, failed[0]);
    }

    /**
     * Rellena los huecos de aire bajo la superficie en un cilindro de radio {@code radius} alrededor de
     * (cx, cy, cz). En cada columna baja desde cy hasta {@code depth} bloques, y se detiene al
     * encontrar un bloque sólido.
     */
    public static Edit fillHoles(World level, int cx, int cy, int cz, int radius, int depth, Blk template) {
        long side = 2L * radius + 1;
        if (side * side * depth > MAX_VOLUME) {
            throw new IllegalArgumentException("El relleno supera el máximo de " + MAX_VOLUME + " bloques.");
        }
        ChangeLog log = new ChangeLog();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }
                for (int i = 0; i < depth; i++) {
                    int y = cy - i;
                    Blk b = read(level, cx + dx, y, cz + dz);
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
    public static Edit green(Region region, Blk grass, Blk dirt) {
        checkVolume(region);
        World level = region.level();
        ChangeLog log = new ChangeLog();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    Blk here = read(level, x, y, z);
                    if (here == null || !dirt.id().equals(here.id())) {
                        continue;
                    }
                    Blk above = read(level, x, y + 1, z);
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
        World level = region.level();
        java.util.Map<String, Long> counts = new java.util.HashMap<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    Blk b = read(level, x, y, z);
                    String key = b == null || b.unknown() ? "(ilegible)" : b.id();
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
    public static Edit removeAbove(Region region, int layers, Blk air) {
        Region target = new Region(region.level(), region.minX(), region.maxY() + 1, region.minZ(),
                region.maxX(), region.maxY() + layers, region.maxZ());
        return fill(target, air);
    }

    /** Borra {@code layers} capas de bloques justo debajo de la región (solo sus columnas). */
    public static Edit removeBelow(Region region, int layers, Blk air) {
        Region target = new Region(region.level(), region.minX(), region.minY() - layers, region.minZ(),
                region.maxX(), region.minY() - 1, region.maxZ());
        return fill(target, air);
    }

    /**
     * Restaura los bloques anteriores de una operación y devuelve la operación inversa
     * (con lo que había antes de restaurar), para poder rehacerla.
     */
    public static Edit restore(Edit edit) {
        return runSync(BatchJob.restore(edit));
    }

    /** Ejecuta un trabajo por lotes hasta el final, en el hilo actual. Solo para operaciones pequeñas. */
    static Edit runSync(BatchJob job) {
        while (!job.step()) {
            // Cada paso respeta el presupuesto de tiempo; aquí se espera a que termine.
        }
        if (job.error() != null) {
            throw job.error();
        }
        return job.result();
    }

    /** Mueve el contenido de la región {@code (dx, dy, dz)} bloques y deja {@code air} donde estaba. */
    public static Edit move(Region region, int dx, int dy, int dz, Blk air) {
        checkVolume(region);
        Clipboard.Clip clip = Clipboard.copy(region, region.minX(), region.minY(), region.minZ());
        Edit cleared = fill(region, air);
        Edit pasted = Clipboard.paste(clip, region.level(),
                region.minX() + dx, region.minY() + dy, region.minZ() + dz);
        ChangeLog all = new ChangeLog().addAll(cleared.changes()).addAll(pasted.changes());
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
        ChangeLog all = new ChangeLog();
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
    public static Edit overlay(Region region, Blk block) {
        checkVolume(region);
        World level = region.level();
        ChangeLog log = new ChangeLog();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int z = region.minZ(); z <= region.maxZ(); z++) {
                for (int y = region.maxY(); y >= region.minY(); y--) {
                    Blk top = read(level, x, y, z);
                    if (top == null || isAir(top)) {
                        continue;
                    }
                    Blk above = read(level, x, y + 1, z);
                    if (above != null && isAir(above)) {
                        place(level, log, x, y + 1, z, block);
                    }
                    break;
                }
            }
        }
        return new Edit(level, region.volume(), log);
    }

    private static boolean isAir(Blk block) {
        return RegionEditor.AIR.equals(block.id());
    }

    private static Blk read(World level, int x, int y, int z) {
        try {
            return level.block(x, y, z);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Cuenta los bloques rotos de la región por su nombre original. Solo lee: no cambia nada. Un bloque sin nombre
     * guardado se cuenta como "(sin nombre)".
     */
    public static Map<String, Long> scanBroken(Region region) {
        checkVolume(region);
        World level = region.level();
        Map<String, Long> counts = new HashMap<>();
        for (int x = region.minX(); x <= region.maxX(); x++) {
            for (int y = region.minY(); y <= region.maxY(); y++) {
                for (int z = region.minZ(); z <= region.maxZ(); z++) {
                    if (!level.inYRange(y)) {
                        continue;
                    }
                    for (int layer = 0; layer <= level.maxBlockLayer(); layer++) {
                        Blk block = BatchJob.read(level, x, y, z, layer);
                        if (block != null && isBroken(block)) {
                            String name = block.diagnosticId();
                            counts.merge(name == null ? "(sin nombre)" : name, 1L, Long::sum);
                        }
                    }
                }
            }
        }
        return counts;
    }

    static boolean isBroken(Blk block) {
        // null means that the adapter could not read the position. It must not be
        // treated as a corrupt block because replacing it could overwrite valid terrain.
        if (block == null) {
            return false;
        }
        if (block.unknown()) {
            return true;
        }
        try {
            return !Platform.host().blocks().registered(block.id());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void place(World level, ChangeLog log, int x, int y, int z, Blk template) {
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
    public static Change placeAt(World level, int x, int y, int z, Blk template) {
        return placeAt(level, x, y, z, template, null);
    }

    /**
     * Igual que {@link #placeAt(Level, int, int, int, Block)}, pero cuenta en {@code failed[0]} las posiciones que
     * no se pudieron escribir (fuera de la altura del mundo o con error). {@code failed} puede ser null.
     */
    static Change placeAt(World level, int x, int y, int z, Blk template, long[] failed) {
        return placeAt(level, x, y, z, 0, template, failed);
    }

    /** Coloca un bloque en una capa concreta y conserva esa capa para //undo. */
    static Change placeAt(World level, int x, int y, int z, int layer, Blk template, long[] failed) {
        if (!level.inYRange(y) || layer < 0 || layer > level.maxBlockLayer() || template == null) {
            countFailure(failed);
            return null;
        }
        try {
            Blk before = BatchJob.read(level, x, y, z, layer);
            if (before == null) {
                countFailure(failed);
                return null;
            }
            if (level.setBlock(x, y, z, layer, template)) {
                return new Change(x, y, z, layer, before);
            }
        } catch (RuntimeException ignored) {
            countFailure(failed);
        }
        return null;
    }

    private static void countFailure(long[] failed) {
        if (failed != null) {
            failed[0]++;
        }
    }

    /**
     * Genera o carga el chunk que contiene (x, z) antes de escribir en él. Si el chunk solo existe como vacío,
     * el generador de terreno lo rellenaría después y borraría lo que ya se pegó.
     */
    static void prepareChunk(World level, int chunkX, int chunkZ) {
        try {
            level.prepareChunk(chunkX, chunkZ);
        } catch (RuntimeException ignored) {
            // Si el chunk no se puede generar, la escritura sigue y los bloques que no entren se cuentan como fallidos.
        }
    }

    /** Coloca un bloque en una sola posición (por ejemplo, la plataforma de //up) como edición deshacible. */
    public static Edit platformAt(World level, int x, int y, int z, Blk template) {
        ChangeLog log = new ChangeLog();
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
