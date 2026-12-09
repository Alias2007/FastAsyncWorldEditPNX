package com.fastasyncworldedit.pnx;

import org.powernukkitx.Server;
import org.powernukkitx.block.Block;
import org.powernukkitx.command.CommandSender;
import org.powernukkitx.level.Level;
import org.powernukkitx.level.format.ChunkSection;
import org.powernukkitx.level.format.IChunk;
import org.powernukkitx.level.format.LevelProvider;
import org.powernukkitx.scheduler.AsyncTask;
import org.powernukkitx.scheduler.TaskHandler;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Analiza todo un mundo buscando bloques rotos (//worldfix sin -s). Los chunks se cargan de a poco, con el mismo
 * presupuesto de tiempo por tick que los lotes, y se descargan al terminar si no estaban cargados antes. Solo lee:
 * no cambia ningún bloque.
 */
final class WorldScan {
    /** Tiempo máximo por tick que el análisis puede usar. */
    static final long TICK_BUDGET_NANOS = 20_000_000L;

    /** Tipo de clave de LevelDB que guarda la versión de cada chunk ("," en PNX, ver LevelDBKeyUtil.VERSION). */
    static final byte VERSION_TAG = ',';

    /** Cada cuánto se informa el avance al que lo pidió (consola o jugador). */
    static final long PROGRESS_EVERY_NANOS = 5_000_000_000L;

    /** Mundos con un análisis en curso: uno por mundo. */
    private static final Set<String> ACTIVE = new HashSet<>();

    private final Level level;
    private final long[] chunks;
    private final Map<String, Long> counts = new HashMap<>();
    private final boolean fix;
    /** Bloque que reemplaza a todos los rotos; null: restaurar el nombre original, o usar {@link #fallback}. */
    private final Block explicit;
    private final Block fallback;
    private final ChangeLog log = new ChangeLog();
    private final long[] failed = new long[1];
    private long changed;
    private int next;
    private long skipped;
    private long lastReport = System.nanoTime();
    private TaskHandler handler;
    /** Quien pidió el análisis: su historial es el que deshace //undo. */
    private String owner = "";

    /** Solo análisis: no cambia nada. */
    WorldScan(Level level, long[] chunks) {
        this(level, chunks, false, null, null);
    }

    /** Con {@code fix}, cada bloque roto se reemplaza y el cambio queda en el historial (//undo). */
    WorldScan(Level level, long[] chunks, boolean fix, Block explicit, Block fallback) {
        this.level = level;
        this.chunks = chunks;
        this.fix = fix;
        this.explicit = explicit;
        this.fallback = fallback;
    }

    /** Empaqueta (x, z) de un chunk en un solo long. */
    static long pack(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xffffffffL);
    }

    static int unpackX(long packed) {
        return (int) (packed >> 32);
    }

    static int unpackZ(long packed) {
        return (int) packed;
    }

    /**
     * Lee el (x, z) de una clave de LevelDB de versión de chunk del overworld: 4 bytes x, 4 bytes z en little-endian y
     * el tipo. Devuelve -1 si la clave no es de ese tipo (otra dimensión, otro registro, etc.).
     */
    static long decodeVersionKey(byte[] key) {
        if (key == null || key.length != 9 || key[8] != VERSION_TAG) {
            return -1L;
        }
        int x = (key[0] & 0xff) | ((key[1] & 0xff) << 8) | ((key[2] & 0xff) << 16) | ((key[3] & 0xff) << 24);
        int z = (key[4] & 0xff) | ((key[5] & 0xff) << 8) | ((key[6] & 0xff) << 16) | ((key[7] & 0xff) << 24);
        return pack(x, z);
    }

    /**
     * Lista los chunks guardados del overworld leyendo las claves de LevelDB, sin cargarlos. Puede tardar mucho en
     * mundos grandes: se llama desde un hilo asíncrono. La base se maneja por reflexión porque su librería no está
     * en el classpath de compilación del plugin.
     */
    static long[] listStoredChunks(LevelProvider provider) throws ReflectiveOperationException {
        Object storage = provider.getClass().getMethod("getStorage").invoke(provider);
        Object db = storage.getClass().getMethod("getDb").invoke(storage);
        Class<?> dbClass = Class.forName("org.iq80.leveldb.DB");
        Class<?> iterClass = Class.forName("org.iq80.leveldb.DBIterator");
        Object it = dbClass.getMethod("iterator").invoke(db);
        Method seekToFirst = iterClass.getMethod("seekToFirst");
        Method hasNext = iterClass.getMethod("hasNext");
        Method peekNext = iterClass.getMethod("peekNext");
        Method next = iterClass.getMethod("next");
        Method close = iterClass.getMethod("close");
        long[] found = new long[1024];
        int n = 0;
        try {
            seekToFirst.invoke(it);
            while ((Boolean) hasNext.invoke(it)) {
                Map.Entry<?, ?> entry = (Map.Entry<?, ?>) peekNext.invoke(it);
                byte[] key = (byte[]) entry.getKey();
                next.invoke(it);
                long packed = decodeVersionKey(key);
                if (packed == -1L) {
                    continue;
                }
                if (n == found.length) {
                    found = Arrays.copyOf(found, n * 2);
                }
                found[n++] = packed;
            }
        } finally {
            close.invoke(it);
        }
        return Arrays.copyOf(found, n);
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
        return chunks.length;
    }

    /** Chunks guardados que no se pudieron cargar. */
    long skipped() {
        return skipped;
    }

    /** Analiza chunks hasta agotar el presupuesto del tick. Devuelve true cuando ya no queda ninguno. */
    boolean step() {
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        LevelProvider provider = level.getProvider();
        while (next < chunks.length) {
            scanChunk(provider, unpackX(chunks[next]), unpackZ(chunks[next]));
            next++;
            if (System.nanoTime() > deadline) {
                break;
            }
        }
        return next >= chunks.length;
    }

    private void scanChunk(LevelProvider provider, int chunkX, int chunkZ) {
        boolean wasLoaded = provider.isChunkLoaded(chunkX, chunkZ);
        if (!wasLoaded && !provider.loadChunk(chunkX, chunkZ, false)) {
            skipped++;
            return;
        }
        boolean dirty = false;
        try {
            IChunk chunk = provider.getLoadedChunk(chunkX, chunkZ);
            if (chunk == null) {
                skipped++;
                return;
            }
            for (ChunkSection section : chunk.getSections()) {
                if (section == null || section.isEmpty()) {
                    continue;
                }
                int baseY = section.y() * 16;
                for (int x = 0; x < 16; x++) {
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            int wx = chunkX * 16 + x;
                            int wy = baseY + y;
                            int wz = chunkZ * 16 + z;
                            Block block = level.getBlock(wx, wy, wz, 0, false);
                            if (block == null || !RegionEditor.isBroken(block)) {
                                continue;
                            }
                            String name = BatchJob.originalName(block);
                            counts.merge(name == null ? "(sin nombre)" : name, 1L, Long::sum);
                            if (fix) {
                                RegionEditor.Change c = RegionEditor.placeAt(level, wx, wy, wz, replacementFor(block), failed);
                                if (c != null) {
                                    log.add(c);
                                    changed++;
                                    dirty = true;
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            // Descargar sin guardar tira los cambios de la reparación: el chunk se guarda antes.
            if (dirty) {
                saveChunk(provider, chunkX, chunkZ);
            }
            // Solo se descarga lo que este análisis cargó: los chunks de los jugadores se quedan como estaban.
            if (!wasLoaded) {
                provider.unloadChunk(chunkX, chunkZ, true);
            }
        }
    }

    private void saveChunk(LevelProvider provider, int chunkX, int chunkZ) {
        try {
            provider.saveChunk(chunkX, chunkZ);
        } catch (RuntimeException e) {
            failed[0]++;
        }
    }

    /** Bloque que reemplaza a uno roto: el explícito, o su nombre original si PNX lo tiene, o el de respaldo. */
    private Block replacementFor(Block broken) {
        if (explicit != null) {
            return explicit;
        }
        Block original = BatchJob.originalBlock(broken);
        return original != null ? original : fallback;
    }

    /**
     * Empieza el análisis de un mundo: primero lista los chunks en un hilo aparte (leer la base puede tardar), y
     * después los analiza por tick sin trabar el servidor. Lo puede pedir un jugador o la consola.
     */
    static void start(CommandSender sender, Level level) {
        start(sender, level, false, null, null);
    }

    /** Con {@code fix}, además de analizar repara los bloques rotos (ver {@link #replacementFor}). */
    static void start(CommandSender sender, Level level, boolean fix, Block explicit, Block fallback) {
        String world = level.getName();
        if (!ACTIVE.add(world)) {
            sender.sendMessage(Commands.ERR + "Ya hay un análisis en curso del mundo " + world + ".");
            return;
        }
        sender.sendMessage(Commands.OK + (fix ? "Reparando" : "Analizando") + " el mundo " + world + ": listando chunks...");
        Server.getInstance().getScheduler().scheduleAsyncTask(new AsyncTask() {
            private long[] found;
            private String error;

            @Override
            public void onRun() {
                try {
                    found = listStoredChunks(level.getProvider());
                } catch (ReflectiveOperationException | RuntimeException e) {
                    error = e.toString();
                }
            }

            @Override
            public void onCompletion(Server server) {
                if (error != null) {
                    ACTIVE.remove(world);
                    sender.sendMessage(Commands.ERR + "No se pudo leer el mundo: " + error);
                    return;
                }
                WorldScan job = new WorldScan(level, found, fix, explicit, fallback);
                job.owner = sender.getName();
                sender.sendMessage(Commands.OK + (fix ? "Reparando " : "Analizando ") + found.length
                        + " chunks de " + world + "...");
                job.handler = Server.getInstance().getScheduler()
                        .scheduleRepeatingTask(() -> job.tick(world, sender), 1, false);
            }
        });
    }

    private void tick(String world, CommandSender sender) {
        try {
            if (!step()) {
                long now = System.nanoTime();
                if (now - lastReport >= PROGRESS_EVERY_NANOS) {
                    lastReport = now;
                    sender.sendMessage(Commands.OK + progressLine());
                }
                return;
            }
        } catch (RuntimeException e) {
            finish(world);
            sender.sendMessage(Commands.ERR + "El análisis se detuvo: " + e);
            return;
        }
        finish(world);
        sender.sendMessage(Commands.OK + "Mundo " + world + " analizado: " + analyzed() + " de " + total()
                + " chunks, " + skipped + " no se pudieron cargar.");
        Commands.printBroken(sender, counts);
        if (fix) {
            if (changed > 0) {
                History.push(owner, new RegionEditor.Edit(level, changed, log, failed[0]));
            }
            sender.sendMessage(Commands.OK + "Reparados " + Commands.fmt(changed) + " bloques en " + world
                    + (changed > 0 ? ". Para deshacerlo: //undo." : ".") + Commands.failureNote(failed[0]));
        }
    }

    /** Avance: chunks analizados sobre el total, con porcentaje, y los bloques rotos encontrados hasta ahora. */
    String progressLine() {
        long broken = counts.values().stream().mapToLong(Long::longValue).sum();
        int total = chunks.length;
        long percent = total == 0 ? 100 : (long) analyzed() * 100 / total;
        return "Analizando " + analyzed() + " de " + total + " chunks (" + percent + "%), "
                + broken + " bloques rotos hasta ahora.";
    }

    private void finish(String world) {
        if (handler != null) {
            handler.cancel();
        }
        ACTIVE.remove(world);
    }
}
