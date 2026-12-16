package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.Selections.Region;
import com.fastasyncworldedit.pnx.platform.*;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Operación que se aplica por partes. Cada {@link #step()} procesa posiciones durante un tiempo fijo y
 * devuelve el control al servidor, así que volúmenes grandes no congelan el hilo principal.
 *
 * <p>Los cambios se guardan en un {@link ChangeLog} con el contenido anterior de cada bloque, así que la
 * operación completa, parcial o cancelada se puede deshacer con //undo.</p>
 */
public final class BatchJob {

    /** Tiempo máximo por tick dedicado a esta operación. */
    public static final long TICK_BUDGET_NANOS = 20_000_000L;

    /** Un bloque deseado en una posición y capa. Si {@code block} es null, esa posición no se toca. */
    public record Target(int x, int y, int z, int layer, Blk block) {
        public Target(int x, int y, int z, Blk block) {
            this(x, y, z, 0, block);
        }
    }

    /** Regla de una caja: el bloque que debe quedar en la posición, o null para no tocarla. */
    public interface Rule {
        Blk at(World level, int x, int y, int z);
    }

    /** Regla de reparación que también recibe la capa del bloque. */
    public interface LayerRule {
        Blk at(World level, int x, int y, int z, int layer);
    }

    /** Origen de las posiciones que procesa el trabajo. */
    public interface Source {
        /** @return la siguiente posición, o null si ya no quedan. */
        Target next();

        /** Número de posiciones que recorre el origen, para mostrar el progreso. */
        long total();

        /** true si ninguna posición aparece dos veces. */
        boolean uniquePositions();

        /** Libera los recursos del origen cuando el trabajo termina o se cancela. */
        default void close() {
        }
    }

    private final World level;
    private final Source source;
    private final ChangeLog log;
    private final long total;
    private long scanned;
    private long failed;
    private int lastCx = Integer.MIN_VALUE;
    private int lastCz = Integer.MIN_VALUE;
    private boolean finished;
    private boolean cancelled;
    private RuntimeException error;

    public BatchJob(World level, Source source) {
        this.level = level;
        this.source = source;
        this.log = new ChangeLog(source.uniquePositions());
        this.total = source.total();
    }

    /** Rellena la región con un bloque. */
    public static BatchJob fill(Region region, Blk template) {
        return box(region, (level, x, y, z) -> template);
    }

    /** Reemplaza los bloques de la región que cumplen la máscara por un bloque del patrón. */
    public static BatchJob replace(Region region, Replace.Mask mask, Replace.BlockPattern pattern) {
        return box(region, (level, x, y, z) -> mask.matches(read(level, x, y, z)) ? pattern.pick() : null);
    }

    /** Paredes laterales de la región, en todas las alturas. */
    public static BatchJob walls(Region region, Blk template) {
        return box(region, (level, x, y, z) -> (x == region.minX() || x == region.maxX()
                || z == region.minZ() || z == region.maxZ()) ? template : null);
    }

    /** Todas las caras de la región: laterales, techo y suelo. */
    public static BatchJob faces(Region region, Blk template) {
        return box(region, (level, x, y, z) -> (x == region.minX() || x == region.maxX()
                || y == region.minY() || y == region.maxY()
                || z == region.minZ() || z == region.maxZ()) ? template : null);
    }

    /**
     * Repara bloques con id no válido o bugueados.
     *
     * Orden para cada bloque roto: bloque elegido por el jugador, id original guardado por PNX, bloque más común
     * entre los vecinos y, por último, {@code fallback}.
     *
     * @param explicit bloque fijo que eligió el jugador, o null para no forzar ninguno
     * @param fallback bloque que se usa si no hay original ni vecinos válidos y no se eligió uno
     * @param treeOnly solo los bloques pegados a un tronco, madera u hoja conocidos (se reconocen por sus vecinos)
     */
    public static BatchJob fixBroken(Region region, Blk explicit, Blk fallback, boolean treeOnly) {
        Blk air = RegionEditor.resolve(RegionEditor.AIR);
        return layeredBox(region, (level, x, y, z, layer) -> {
            Blk broken = read(level, x, y, z, layer);
            if (!RegionEditor.isBroken(broken)) {
                return null;
            }
            if (treeOnly && (layer != 0 || !touchesTree(level, x, y, z))) {
                return null;
            }
            if (explicit != null) {
                return explicit;
            }
            Blk original = originalBlock(broken);
            if (original != null) {
                return original;
            }
            Blk neighbour = dominantNeighbour(level, x, y, z, layer);
            if (neighbour != null) {
                return neighbour;
            }
            return layer == 0 ? fallback : air;
        });
    }

    /**
     * Bloque con el que se repara un bloque roto, o null si no hay ninguno. Se usa el estado por defecto del bloque
     * elegido, porque PNX no ofrece buscar el estado exacto (orientación, variante) a partir de su hash.
     */
    static Blk originalBlock(Blk broken) {
        String repair = repairName(broken);
        if (repair == null) {
            return null;
        }
        try {
            return Platform.host().blocks().get(repair);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Id registrado en PNX con el que se repara un bloque roto. Si el nombre original está registrado, es ese.
     * Si no, se traduce el nombre con sus estados (madera, color, variante) como en los esquemas.
     *
     * @return el id registrado, o null si ningún candidato existe en PNX
     */
    static String repairName(Blk broken) {
        String name = originalName(broken);
        if (name == null) {
            return null;
        }
        String canonical = RegionEditor.canonicalId(name);
        if (canonical != null) {
            return canonical;
        }
        return LegacyNames.repairFor(name, originalStates(broken));
    }

    /** Estados originales del bloque roto, como texto. Vacío si no hay. */
    static Map<String, String> originalStates(Blk broken) {
        return broken == null ? Map.of() : broken.states();
    }

    /** Nombre original del bloque roto (p. ej. "minecraft:grass_path"), tal como lo guardó el mundo. */
    static String originalName(Blk broken) {
        return broken == null ? null : broken.id();
    }

    /** El bloque válido que más se repite entre las seis caras. Aire y bloques rotos no cuentan. */
    static Blk dominantNeighbour(World level, int x, int y, int z) {
        return dominantNeighbour(level, x, y, z, 0);
    }

    /** El bloque válido más repetido entre las seis caras de la misma capa. */
    static Blk dominantNeighbour(World level, int x, int y, int z, int layer) {
        int[][] faces = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        Blk best = null;
        int bestCount = 0;
        for (int[] f : faces) {
            Blk b = read(level, x + f[0], y + f[1], z + f[2], layer);
            if (b == null || RegionEditor.isBroken(b) || RegionEditor.AIR.equals(b.id())) {
                continue;
            }
            int count = counts.merge(b.id(), 1, Integer::sum);
            if (count > bestCount) {
                bestCount = count;
                best = b;
            }
        }
        return best;
    }

    /** true si alguna cara del bloque es un tronco, madera u hoja conocidos. */
    static boolean touchesTree(World level, int x, int y, int z) {
        return isTree(read(level, x + 1, y, z)) || isTree(read(level, x - 1, y, z))
                || isTree(read(level, x, y + 1, z)) || isTree(read(level, x, y - 1, z))
                || isTree(read(level, x, y, z + 1)) || isTree(read(level, x, y, z - 1));
    }

    static boolean isTree(Blk block) {
        if (block == null || RegionEditor.isBroken(block)) {
            return false;
        }
        String id = block.id();
        return id.contains("_log") || id.contains("_wood") || id.contains("_leaves");
    }

    /** Restaura el contenido anterior de una operación (deshacer o rehacer). */
    public static BatchJob restore(RegionEditor.Edit edit) {
        return new BatchJob(edit.level(), new LogSource(edit.changes()));
    }

    private static BatchJob box(Region region, Rule rule) {
        return new BatchJob(region.level(), new BoxSource(region, rule));
    }

    private static BatchJob layeredBox(Region region, LayerRule rule) {
        return new BatchJob(region.level(), new LayeredBoxSource(region, rule));
    }

    /**
     * Procesa posiciones hasta agotar el presupuesto del tick.
     *
     * @return true si el trabajo terminó (completo, cancelado o con error)
     */
    public boolean step() {
        if (finished) {
            return true;
        }
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        try {
            for (long i = 1; ; i++) {
                if ((i & 1023) == 0) {
                    if (log.diskBytes() > History.MAX_DISK_BYTES) {
                        error = new IllegalStateException("el deshacer ocuparía más de "
                                + (History.MAX_DISK_BYTES >> 30) + " GB; la operación se detuvo aquí");
                        finish();
                        return true;
                    }
                    if (System.nanoTime() > deadline) {
                        return false;
                    }
                }
                Target target = source.next();
                if (target == null) {
                    finish();
                    return true;
                }
                scanned++;
                if (target.block() != null) {
                    apply(target);
                }
            }
        } catch (RuntimeException e) {
            error = e;
            finish();
            return true;
        }
    }

    /** Detiene el trabajo. Lo ya cambiado queda registrado para deshacerlo. */
    public void cancel() {
        if (!finished) {
            cancelled = true;
            finish();
        }
    }

    /** Cierra el registro y devuelve la operación con todo lo cambiado hasta ahora. */
    public RegionEditor.Edit result() {
        log.seal();
        return new RegionEditor.Edit(level, scanned, log, failed);
    }

    public boolean finished() {
        return finished;
    }

    public boolean cancelled() {
        return cancelled;
    }

    /** Error que detuvo el trabajo, o null si no hubo. */
    public RuntimeException error() {
        return error;
    }

    public long scanned() {
        return scanned;
    }

    /** Posiciones que no se pudieron escribir (fuera de la altura del mundo o con error). */
    public long failed() {
        return failed;
    }

    public long total() {
        return total;
    }

    public long changed() {
        return log.count();
    }

    private void finish() {
        finished = true;
        source.close();
    }

    private void apply(Target target) {
        if (!target.block().placeable()) {
            failed++;
            return;
        }
        if (!level.inYRange(target.y())) {
            failed++;
            return;
        }
        int cx = target.x() >> 4;
        int cz = target.z() >> 4;
        if (cx != lastCx || cz != lastCz) {
            lastCx = cx;
            lastCz = cz;
            RegionEditor.prepareChunk(level, cx, cz);
        }
        Blk current = read(level, target.x(), target.y(), target.z(), target.layer());
        boolean wrote;
        try {
            // direct=false: los paquetes se agrupan por chunk al final del tick.
            wrote = level.setBlock(target.x(), target.y(), target.z(), target.layer(), target.block());
        } catch (RuntimeException ignored) {
            failed++;
            return;
        }
        if (wrote) {
            log.add(new RegionEditor.Change(target.x(), target.y(), target.z(), target.layer(),
                    current == null ? null : current));
        }
    }

    /** Lee la capa principal. Devuelve null si el nivel no la puede leer. */
    static Blk read(World level, int x, int y, int z) {
        return read(level, x, y, z, 0);
    }

    /** Lee una capa concreta. Devuelve null si el nivel no la puede leer. */
    static Blk read(World level, int x, int y, int z, int layer) {
        try {
            return level.block(x, y, z, layer);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Recorre la caja región por región, en orden X, Z, Y. */
    private static final class BoxSource implements Source {
        private final Region region;
        private final Rule rule;
        private final long total;
        private int x;
        private int y;
        private int z;
        private boolean done;

        BoxSource(Region region, Rule rule) {
            this.region = region;
            this.rule = rule;
            this.total = region.volume();
            this.x = region.minX();
            this.y = region.minY();
            this.z = region.minZ();
        }

        @Override
        public Target next() {
            if (done) {
                return null;
            }
            int cx = x;
            int cy = y;
            int cz = z;
            Blk block = rule.at(region.level(), cx, cy, cz);
            if (++z > region.maxZ()) {
                z = region.minZ();
                if (++y > region.maxY()) {
                    y = region.minY();
                    if (++x > region.maxX()) {
                        done = true;
                    }
                }
            }
            return new Target(cx, cy, cz, block);
        }

        @Override
        public long total() {
            return total;
        }

        @Override
        public boolean uniquePositions() {
            return true;
        }
    }

    /** Recorre todas las posiciones y capas admitidas por el mundo para reparar bloques. */
    private static final class LayeredBoxSource implements Source {
        private final Region region;
        private final LayerRule rule;
        private final int maxLayer;
        private final long total;
        private int x;
        private int y;
        private int z;
        private int layer;
        private boolean done;

        LayeredBoxSource(Region region, LayerRule rule) {
            this.region = region;
            this.rule = rule;
            this.maxLayer = Math.max(0, region.level().maxBlockLayer());
            this.total = Math.multiplyExact(region.volume(), (long) maxLayer + 1L);
            this.x = region.minX();
            this.y = region.minY();
            this.z = region.minZ();
        }

        @Override
        public Target next() {
            if (done) {
                return null;
            }
            int cx = x;
            int cy = y;
            int cz = z;
            int currentLayer = layer;
            Blk block = rule.at(region.level(), cx, cy, cz, currentLayer);
            if (++layer > maxLayer) {
                layer = 0;
                if (++z > region.maxZ()) {
                    z = region.minZ();
                    if (++y > region.maxY()) {
                        y = region.minY();
                        if (++x > region.maxX()) {
                            done = true;
                        }
                    }
                }
            }
            return new Target(cx, cy, cz, currentLayer, block);
        }

        @Override
        public long total() {
            return total;
        }

        @Override
        public boolean uniquePositions() {
            return true;
        }
    }

    /**
     * Apila una selección repetida en dirección, guardando los cambios en lotes para no bloquear el servidor.
     * La región original se copia una sola vez y cada repetición se coloca pegada a la anterior.
     */
    public static BatchJob stack(Region region, int dx, int dy, int dz, int count) {
        if (region.volume() > RegionEditor.STACK_BASE_MAX_VOLUME) {
            throw new IllegalArgumentException("La selección base de //stack no puede superar "
                    + RegionEditor.STACK_BASE_MAX_VOLUME + " bloques.");
        }
        if (count < 1 || count > RegionEditor.STACK_MAX_COUNT) {
            throw new IllegalArgumentException("La cantidad de //stack debe estar entre 1 y "
                    + RegionEditor.STACK_MAX_COUNT + ".");
        }
        long total = Math.multiplyExact(region.volume(), (long) count);
        if (total > RegionEditor.STACK_MAX_VOLUME) {
            throw new IllegalArgumentException("El apilado produciría " + total + " posiciones; el máximo es "
                    + RegionEditor.STACK_MAX_VOLUME + " bloques por operación.");
        }
        Clipboard.Clip clip = Clipboard.copy(region, region.minX(), region.minY(), region.minZ());
        return new BatchJob(region.level(), new StackSource(clip, region.minX(), region.minY(), region.minZ(),
                dx, dy, dz, count));
    }

    /**
     * Pega un portapapeles por lotes, con la esquina mínima en (px+offX, py+offY, pz+offZ).
     * Las celdas vacías (null) no se tocan.
     */
    public static BatchJob paste(Clipboard.Clip clip, World level, int px, int py, int pz) {
        return new BatchJob(level, new ClipSource(clip, px + clip.offX(), py + clip.offY(), pz + clip.offZ()));
    }

    /** Recorre cada repetición del portapapeles en orden de celda, sin duplicar posiciones. */
    private static final class StackSource implements Source {
        private final Clipboard.Clip clip;
        private final int originX;
        private final int originY;
        private final int originZ;
        private final int dx;
        private final int dy;
        private final int dz;
        private final long perCopy;
        private final long total;
        private long index;

        StackSource(Clipboard.Clip clip, int originX, int originY, int originZ,
                int dx, int dy, int dz, int count) {
            this.clip = clip;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
            this.perCopy = clip.volume();
            this.total = Math.multiplyExact(perCopy, (long) count);
        }

        @Override
        public Target next() {
            while (index < total) {
                long current = index++;
                long copy = current / perCopy + 1L;
                int cell = (int) (current % perCopy);
                Blk block = clip.blockAt(cell);
                if (block == null) {
                    continue;
                }
                long plane = (long) clip.sizeY() * clip.sizeZ();
                int x = (int) (cell / plane);
                int y = (cell / clip.sizeZ()) % clip.sizeY();
                int z = cell % clip.sizeZ();
                int targetX = Math.toIntExact((long) originX + (long) dx * clip.sizeX() * copy + x);
                int targetY = Math.toIntExact((long) originY + (long) dy * clip.sizeY() * copy + y);
                int targetZ = Math.toIntExact((long) originZ + (long) dz * clip.sizeZ() * copy + z);
                return new Target(targetX, targetY, targetZ, block);
            }
            return null;
        }

        @Override
        public long total() {
            return total;
        }

        @Override
        public boolean uniquePositions() {
            return true;
        }
    }

    /**
     * Recorre las celdas de un portapapeles. El índice lineal de Clip.blocks() es (x * sizeY + y) * sizeZ + z,
     * así que se puede despejar x, y, z a partir del índice.
     */
    private static final class ClipSource implements Source {
        private final Clipboard.Clip clip;
        private final int baseX;
        private final int baseY;
        private final int baseZ;
        private final long total;
        private long index;

        ClipSource(Clipboard.Clip clip, int baseX, int baseY, int baseZ) {
            this.clip = clip;
            this.baseX = baseX;
            this.baseY = baseY;
            this.baseZ = baseZ;
            this.total = clip.volume();
        }

        @Override
        public Target next() {
            while (index < total) {
                int i = (int) index;
                index++;
                Blk block = clip.blockAt(i);
                if (block == null) {
                    continue;
                }
                long plane = (long) clip.sizeY() * clip.sizeZ();
                int x = (int) (i / plane);
                int y = (i / clip.sizeZ()) % clip.sizeY();
                int z = i % clip.sizeZ();
                return new Target(baseX + x, baseY + y, baseZ + z, block);
            }
            return null;
        }

        @Override
        public long total() {
            return total;
        }

        @Override
        public boolean uniquePositions() {
            return true;
        }
    }

    /** Recorre los cambios de un registro, para restaurarlos. */
    private static final class LogSource implements Source {
        private final ChangeLog log;
        private final Iterator<RegionEditor.Change> changes;

        LogSource(ChangeLog log) {
            this.log = log;
            this.changes = log.restoreOrder();
        }

        @Override
        public Target next() {
            if (!changes.hasNext()) {
                return null;
            }
            RegionEditor.Change change = changes.next();
            return new Target(change.x(), change.y(), change.z(), change.layer(), change.before());
        }

        @Override
        public long total() {
            return log.count();
        }

        @Override
        public boolean uniquePositions() {
            return log.unique();
        }

        /** Al terminar la restauración el registro ya no se necesita: se libera el archivo temporal. */
        @Override
        public void close() {
            if (changes instanceof AutoCloseable closeable) {
                try {
                    closeable.close();
                } catch (Exception ignored) {
                    // El archivo se borra igualmente en discard().
                }
            }
            log.discard();
        }
    }
}
