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

    /** Nombres de jugador con un análisis en curso: uno por jugador. */
    private static final Set<String> ACTIVE = new HashSet<>();

    private final Level level;
    private final long[] chunks;
    private final Map<String, Long> counts = new HashMap<>();
    private int next;
    private long skipped;
    private TaskHandler handler;

    WorldScan(Level level, long[] chunks) {
        this.level = level;
        this.chunks = chunks;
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
                            Block block = level.getBlock(chunkX * 16 + x, baseY + y, chunkZ * 16 + z, 0, false);
                            if (block != null && RegionEditor.isBroken(block)) {
                                String name = BatchJob.originalName(block);
                                counts.merge(name == null ? "(sin nombre)" : name, 1L, Long::sum);
                            }
                        }
                    }
                }
            }
        } finally {
            // Solo se descarga lo que este análisis cargó: los chunks de los jugadores se quedan como estaban.
            if (!wasLoaded) {
                provider.unloadChunk(chunkX, chunkZ, true);
            }
        }
    }

    /**
     * Empieza el análisis del mundo del jugador: primero lista los chunks en un hilo aparte (leer la base puede
     * tardar), y después los analiza por tick sin trabar el servidor.
     */
    static void start(CommandSender sender, String playerName, Level level) {
        if (!ACTIVE.add(playerName)) {
            sender.sendMessage(Commands.ERR + "Ya tienes un análisis del mundo en curso.");
            return;
        }
        sender.sendMessage(Commands.OK + "Listando los chunks de " + level.getName() + "...");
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
                    ACTIVE.remove(playerName);
                    sender.sendMessage(Commands.ERR + "No se pudo leer el mundo: " + error);
                    return;
                }
                WorldScan job = new WorldScan(level, found);
                sender.sendMessage(Commands.OK + "Analizando " + found.length + " chunks guardados...");
                job.handler = Server.getInstance().getScheduler()
                        .scheduleRepeatingTask(() -> job.tick(playerName, sender), 1, false);
            }
        });
    }

    private void tick(String playerName, CommandSender sender) {
        try {
            if (!step()) {
                return;
            }
        } catch (RuntimeException e) {
            finish(playerName);
            sender.sendMessage(Commands.ERR + "El análisis se detuvo: " + e);
            return;
        }
        finish(playerName);
        sender.sendMessage(Commands.OK + "Mundo analizado: " + chunks.length + " chunks, "
                + skipped + " no se pudieron cargar.");
        Commands.printBroken(sender, counts);
    }

    private void finish(String playerName) {
        if (handler != null) {
            handler.cancel();
        }
        ACTIVE.remove(playerName);
    }
}
