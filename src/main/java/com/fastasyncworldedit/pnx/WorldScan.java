package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.Actor;
import com.fastasyncworldedit.pnx.platform.Blk;
import com.fastasyncworldedit.pnx.platform.ChunkStore;
import com.fastasyncworldedit.pnx.platform.Platform;
import com.fastasyncworldedit.pnx.platform.Scheduler;
import com.fastasyncworldedit.pnx.platform.World;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Analiza todo un mundo buscando bloques rotos (//worldfix sin -s). Los chunks se cargan de a poco, con el mismo
 * presupuesto de tiempo por tick que los lotes, y se descargan al terminar si no estaban cargados antes. Solo lee:
 * no cambia ningún bloque, salvo con {@code fix}.
 */
public final class WorldScan {

    /** Tiempo máximo por tick que el análisis puede usar. */
    public static final long TICK_BUDGET_NANOS = 20_000_000L;

    /** Tipo de clave de LevelDB que guarda la versión de cada chunk ("," en PNX, ver LevelDBKeyUtil.VERSION). */
    static final byte VERSION_TAG = ',';

    /** Cada cuánto se informa el avance al que lo pidió (consola o jugador). */
    public static final long PROGRESS_EVERY_NANOS = 5_000_000_000L;

    /** Mundos con un análisis en curso: uno por mundo. */
    private static final Set<String> ACTIVE = new HashSet<>();

    private final World level;
    private final long[] found;
    private final Map<String, Long> counts = new HashMap<>();
    private final boolean fix;
    /** Bloque que reemplaza a todos los rotos; null: restaurar el nombre original, o usar {@link #fallback}. */
    private final Blk explicit;
    private final Blk fallback;
    private final ChangeLog log = new ChangeLog();
    private final long[] failed = new long[1];
    private long changed;
    private int next;
    private long skipped;
    private long unreadable;
    private long lastReport = System.nanoTime();
    private Scheduler.TaskHandle handle;
    /** Quien pidió el análisis: su historial es el que deshace //undo. */
    private String owner = "";

    /** Solo análisis: no cambia nada. */
    WorldScan(World level, long[] found) {
        this(level, found, false, null, null);
    }

    /** Con {@code fix}, cada bloque roto se reemplaza y el cambio queda en el historial (//undo). */
    WorldScan(World level, long[] found, boolean fix, Blk explicit, Blk fallback) {
        this.level = level;
        this.found = found;
        this.fix = fix;
        this.explicit = explicit;
        this.fallback = fallback;
    }

    /** Empaqueta (x, z) de un chunk en un solo long. */
    public static long pack(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xffffffffL);
    }

    public static int unpackX(long packed) {
        return (int) (packed >> 32);
    }

    public static int unpackZ(long packed) {
        return (int) packed;
    }

    /**
     * Lee el (x, z) de una clave de LevelDB de versión de chunk del overworld: 4 bytes x, 4 bytes z en little-endian y
     * el tipo. Devuelve -1 si la clave no es de ese tipo (otra dimensión, otro registro, etc.).
     */
    public static long decodeVersionKey(byte[] key) {
        if (key == null || key.length != 9 || key[8] != VERSION_TAG) {
            return -1L;
        }
        int x = (key[0] & 0xff) | ((key[1] & 0xff) << 8) | ((key[2] & 0xff) << 16) | ((key[3] & 0xff) << 24);
        int z = (key[4] & 0xff) | ((key[5] & 0xff) << 8) | ((key[6] & 0xff) << 16) | ((key[7] & 0xff) << 24);
        return pack(x, z);
    }

    /** Bloques rotos encontrados hasta ahora, agrupados por nombre original. */
    Map<String, Long> counts() {
        return counts;
    }

    /** Bloques reemplazados hasta ahora (solo en modo fix). */
    long changed() {
        return changed;
    }

    /** Chunks ya analizados. */
    int analyzed() {
        return next;
    }

    /** Total de chunks guardados que se van a analizar. */
    int total() {
        return found.length;
    }

    /** Chunks guardados que no se pudieron cargar. */
    long skipped() {
        return skipped;
    }

    /** Analiza chunks hasta agotar el presupuesto del tick. Devuelve true cuando ya no queda ninguno. */
    boolean step() {
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        ChunkStore chunks = level.chunks();
        while (next < found.length) {
            scanChunk(chunks, unpackX(found[next]), unpackZ(found[next]));
            next++;
            if (System.nanoTime() > deadline) {
                break;
            }
        }
        return next >= found.length;
    }

    private void scanChunk(ChunkStore chunks, int chunkX, int chunkZ) {
        boolean wasLoaded = chunks.isLoaded(chunkX, chunkZ);
        if (!wasLoaded && !chunks.load(chunkX, chunkZ)) {
            skipped++;
            return;
        }
        boolean dirty = false;
        try {
            int[] sectionYs = chunks.nonEmptySections(chunkX, chunkZ);
            if (sectionYs == null) {
                skipped++;
                return;
            }
            for (int sectionY : sectionYs) {
                int baseY = sectionY * 16;
                for (int x = 0; x < 16; x++) {
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            int wx = chunkX * 16 + x;
                            int wy = baseY + y;
                            int wz = chunkZ * 16 + z;
                            if (!level.inYRange(wy)) {
                                continue;
                            }
                            for (int layer = 0; layer <= level.maxBlockLayer(); layer++) {
                                Blk block;
                                try {
                                    block = level.block(wx, wy, wz, layer);
                                } catch (RuntimeException readError) {
                                    unreadable++;
                                    continue;
                                }
                                if (block == null) {
                                    unreadable++;
                                    continue;
                                }
                                if (!RegionEditor.isBroken(block)) {
                                    continue;
                                }

                                String name = BatchJob.originalName(block);
                                counts.merge(name == null ? "(sin nombre)" : name, 1L, Long::sum);
                                if (fix) {
                                    Blk replacement = replacementFor(block, wx, wy, wz, layer);
                                    if (replacement == null) {
                                        failed[0]++;
                                        continue;
                                    }
                                    RegionEditor.Change change = RegionEditor.placeAt(level, wx, wy, wz,
                                            layer, replacement, failed);
                                    if (change != null) {
                                        log.add(change);
                                        changed++;
                                        dirty = true;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            // Descargar sin guardar tira los cambios de la reparación: el chunk se guarda antes.
            if (dirty) {
                saveChunk(chunks, chunkX, chunkZ);
            }
            // Solo se descarga lo que este análisis cargó: los chunks de los jugadores se quedan como estaban.
            if (!wasLoaded) {
                chunks.unload(chunkX, chunkZ, true);
            }
        }
    }

    private void saveChunk(ChunkStore chunks, int chunkX, int chunkZ) {
        try {
            chunks.save(chunkX, chunkZ);
        } catch (RuntimeException e) {
            failed[0]++;
        }
    }

    /**
     * Orden de reparación: bloque elegido, bloque original si Nukkit-MOT lo reconoce,
     * vecino válido de la misma capa y, por último, un respaldo seguro.
     */
    private Blk replacementFor(Blk broken, int x, int y, int z, int layer) {
        if (explicit != null) {
            return explicit;
        }
        Blk original = BatchJob.originalBlock(broken);
        if (original != null) {
            return original;
        }
        Blk neighbour = BatchJob.dominantNeighbour(level, x, y, z, layer);
        if (neighbour != null) {
            return neighbour;
        }
        return layer == 0 ? fallback : RegionEditor.resolve(RegionEditor.AIR);
    }

    /**
     * Empieza el análisis de un mundo: primero lista los chunks en un hilo aparte (leer la base puede tardar), y
     * después los analiza por tick sin trabar el servidor. Lo puede pedir un jugador o la consola.
     */
    static void start(Actor sender, World level) {
        start(sender, level, false, null, null);
    }

    /** Con {@code fix}, además de analizar repara los bloques rotos (ver {@link #replacementFor}). */
    static void start(Actor sender, World level, boolean fix, Blk explicit, Blk fallback) {
        String world = level.name();
        if (!ACTIVE.add(world)) {
            sender.send(Commands.ERR + "Ya hay un análisis en curso del mundo " + world + ".");
            return;
        }
        sender.send(Commands.OK + (fix ? "Reparando" : "Analizando") + " el mundo " + world + ": listando chunks...");
        long[][] listed = new long[1][];
        String[] error = new String[1];
        Platform.host().scheduler().async(() -> {
            try {
                listed[0] = level.chunks().stored();
            } catch (Exception e) {
                error[0] = e.toString();
            }
        }, () -> {
            if (error[0] != null) {
                ACTIVE.remove(world);
                sender.send(Commands.ERR + "No se pudo leer el mundo: " + error[0]);
                return;
            }
            WorldScan job = new WorldScan(level, listed[0], fix, explicit, fallback);
            job.owner = sender.name();
            sender.send(Commands.OK + (fix ? "Reparando " : "Analizando ") + listed[0].length
                    + " chunks de " + world + "...");
            job.handle = Platform.host().scheduler().repeat(() -> job.tick(world, sender));
        });
    }

    private void tick(String world, Actor sender) {
        try {
            if (!step()) {
                long now = System.nanoTime();
                if (now - lastReport >= PROGRESS_EVERY_NANOS) {
                    lastReport = now;
                    sender.send(Commands.OK + progressLine());
                }
                return;
            }
        } catch (RuntimeException e) {
            finish(world);
            sender.send(Commands.ERR + "El análisis se detuvo: " + e);
            return;
        }
        finish(world);
        sender.send(Commands.OK + "Mundo " + world + " analizado: " + analyzed() + " de " + total() + " chunks, "
                + skipped + " no se pudieron cargar y " + unreadable + " posiciones no se pudieron leer.");
        Commands.printBroken(sender, counts);
        if (fix) {
            if (changed > 0) {
                History.push(owner, new RegionEditor.Edit(level, changed, log, failed[0]));
            }
            sender.send(Commands.OK + "Reparados " + Commands.fmt(changed) + " bloques en " + world
                    + (changed > 0 ? ". Para deshacerlo: //undo." : ".") + Commands.failureNote(failed[0]));
        }
    }

    /** Avance: chunks analizados sobre el total, con porcentaje, y los bloques rotos encontrados hasta ahora. */
    String progressLine() {
        long broken = counts.values().stream().mapToLong(Long::longValue).sum();
        int total = found.length;
        long percent = total == 0 ? 100 : (long) analyzed() * 100 / total;
        return "Analizando " + analyzed() + " de " + total + " chunks (" + percent + "%), "
                + broken + " bloques rotos hasta ahora.";
    }

    private void finish(String world) {
        if (handle != null) {
            handle.cancel();
        }
        ACTIVE.remove(world);
    }
}
