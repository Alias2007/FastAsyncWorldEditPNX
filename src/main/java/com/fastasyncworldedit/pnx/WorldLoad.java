package com.fastasyncworldedit.pnx;

import org.powernukkitx.Server;
import org.powernukkitx.block.Block;
import org.powernukkitx.command.CommandSender;
import org.powernukkitx.level.Level;
import org.powernukkitx.scheduler.AsyncTask;
import org.powernukkitx.scheduler.TaskHandler;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * /mv load &lt;mundo&gt;. Detecta el formato de worlds/&lt;mundo&gt;:
 * <ul>
 *     <li>Bedrock (carpeta db/, LevelDB): se carga el mundo tal cual; PNX lee cada chunk al entrar, así que nada
 *     se pierde ni se convierte. Se cuenta cuántos chunks guardados tiene para confirmarlo.</li>
 *     <li>Java (carpeta region/ con archivos .mca): se crea un mundo PNX nuevo, &lt;mundo&gt;_pnx, y los chunks se
 *     convierten de a poco por tick. El mundo Java original no se toca.</li>
 * </ul>
 */
final class WorldLoad {

    /** Sufijo del mundo PNX que sale de convertir un mundo Java. */
    static final String SUFFIX = "_pnx";
    /** Bloque que reemplaza a los que no tienen equivalente en PNX: el mismo que //fixblock. */
    private static final String UNKNOWN_BLOCK = RegionEditor.DEFAULT_FIX_BLOCK;
    private static final int TOP_UNKNOWN = 5;

    private static final Set<String> ACTIVE = new HashSet<>();

    /** Punto de entrada de /mv load &lt;mundo&gt;. */
    static void start(CommandSender sender, String name) {
        Server server = Server.getInstance();
        File world = new File(server.getDataPath(), "worlds/" + name);
        if (new File(world, "db").isDirectory()) {
            loadBedrock(sender, server, name);
            return;
        }
        File region = new File(world, "region");
        File[] files = region.listFiles((dir, file) -> file.endsWith(".mca"));
        if (files != null && files.length > 0) {
            convertJava(sender, server, name, region);
            return;
        }
        sender.sendMessage(Commands.ERR + "No encontré el mundo " + name + " en worlds/: no tiene db/ (Bedrock) ni "
                + "region/*.mca (Java).");
    }

    private static void loadBedrock(CommandSender sender, Server server, String name) {
        if (server.getLevelByName(name) == null) {
            server.loadLevel(name);
        }
        Level level = server.getLevelByName(name);
        if (level == null) {
            sender.sendMessage(Commands.ERR + "No se pudo cargar el mundo " + name + ".");
            return;
        }
        server.getScheduler().scheduleAsyncTask(new AsyncTask() {
            private long[] found;
            private String error;

            @Override
            public void onRun() {
                try {
                    found = WorldScan.listStoredChunks(level.getProvider());
                } catch (ReflectiveOperationException | RuntimeException e) {
                    error = e.toString();
                }
            }

            @Override
            public void onCompletion(Server s) {
                if (error != null) {
                    sender.sendMessage(Commands.OK + "Mundo " + name + " cargado. No pude contar sus chunks: " + error);
                    return;
                }
                sender.sendMessage(Commands.OK + "Mundo " + name + " cargado con " + Commands.fmt(found.length)
                        + " chunks guardados. Teletransportate con /mv tp " + name + ".");
            }
        });
    }

    private static void convertJava(CommandSender sender, Server server, String name, File regionDir) {
        String target = name + SUFFIX;
        if (!Worlds.validName(target) || server.getLevelByName(target) != null
                || new File(server.getDataPath(), "worlds/" + target).exists()) {
            sender.sendMessage(Commands.ERR + "Ya existe el mundo " + target + ". Usá /mv tp " + target + ".");
            return;
        }
        if (!ACTIVE.add(name)) {
            sender.sendMessage(Commands.ERR + "Ya hay una conversión en curso del mundo " + name + ".");
            return;
        }
        String error = Worlds.create(target, "minecraft:air", false);
        Level level = server.getLevelByName(target);
        if (error != null || level == null) {
            ACTIVE.remove(name);
            sender.sendMessage(Commands.ERR + (error != null ? error : "No se pudo cargar " + target + "."));
            return;
        }
        sender.sendMessage(Commands.OK + "Convirtiendo " + name + " a PNX como " + target + ": listando chunks...");
        server.getScheduler().scheduleAsyncTask(new AsyncTask() {
            private long[] found;
            private String listError;

            @Override
            public void onRun() {
                try {
                    found = listJavaChunks(regionDir);
                } catch (IOException | RuntimeException e) {
                    listError = e.toString();
                }
            }

            @Override
            public void onCompletion(Server s) {
                if (listError != null) {
                    ACTIVE.remove(name);
                    sender.sendMessage(Commands.ERR + "No se pudo leer " + name + ": " + listError);
                    return;
                }
                WorldLoad job = new WorldLoad(sender, name, target, level, regionDir, found);
                sender.sendMessage(Commands.OK + "Convirtiendo " + Commands.fmt(found.length) + " chunks de " + name
                        + "...");
                job.handler = Server.getInstance().getScheduler()
                        .scheduleRepeatingTask(job::tick, 1, false);
            }
        });
    }

    /**
     * Lista los chunks que tienen datos en los archivos de región, en el orden de los archivos. Lee solo la cabecera
     * de cada región (4 KiB), así que es barato incluso en mundos grandes.
     */
    static long[] listJavaChunks(File regionDir) throws IOException {
        File[] files = regionDir.listFiles((dir, file) -> file.endsWith(".mca"));
        if (files == null) {
            throw new IOException("no se puede leer la carpeta region/");
        }
        Arrays.sort(files);
        long[] out = new long[1024];
        int n = 0;
        for (File file : files) {
            int[] region = regionOf(file.getName());
            if (region == null) {
                continue;
            }
            try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
                for (int i = 0; i < Anvil.CHUNKS_PER_REGION; i++) {
                    int location = raf.readInt();
                    if ((location >>> 8) == 0 || (location & 0xff) == 0) {
                        continue;
                    }
                    int chunkX = region[0] * 32 + (i & 31);
                    int chunkZ = region[1] * 32 + (i >> 5);
                    if (n == out.length) {
                        out = Arrays.copyOf(out, out.length * 2);
                    }
                    out[n++] = WorldScan.pack(chunkX, chunkZ);
                }
            }
        }
        return Arrays.copyOf(out, n);
    }

    /** Coordenadas de región de "r.X.Z.mca", o null si el nombre no tiene ese formato. */
    static int[] regionOf(String fileName) {
        String[] parts = fileName.split("\\.");
        if (parts.length != 4 || !parts[0].equals("r") || !parts[3].equals("mca")) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private final CommandSender sender;
    private final String source;
    private final String target;
    private final Level level;
    private final File regionDir;
    private final long[] chunks;
    private final Block fallbackBlock;
    private final Map<String, Long> unknown = new HashMap<>();
    private final Writer writer = new Writer();
    private final long[] failed = new long[1];
    private int next;
    private long converted;
    private long skipped;
    private RandomAccessFile region;
    private int regionX;
    private int regionZ;
    private long lastReport = System.nanoTime();
    private TaskHandler handler;

    private WorldLoad(CommandSender sender, String source, String target, Level level, File regionDir, long[] chunks) {
        this.sender = sender;
        this.source = source;
        this.target = target;
        this.level = level;
        this.regionDir = regionDir;
        this.chunks = chunks;
        this.fallbackBlock = RegionEditor.resolve(UNKNOWN_BLOCK);
    }

    /** Convierte chunks hasta agotar el presupuesto del tick (al menos uno). */
    private void tick() {
        try {
            long deadline = System.nanoTime() + WorldScan.TICK_BUDGET_NANOS;
            while (next < chunks.length && System.nanoTime() < deadline) {
                convert(chunks[next]);
                next++;
            }
            if (next >= chunks.length) {
                finish(null);
                return;
            }
            long now = System.nanoTime();
            if (now - lastReport >= WorldScan.PROGRESS_EVERY_NANOS) {
                lastReport = now;
                long percent = (long) next * 100 / chunks.length;
                sender.sendMessage(Commands.OK + "Convirtiendo " + next + " de " + chunks.length + " chunks ("
                        + percent + "%).");
            }
        } catch (RuntimeException e) {
            finish("La conversión se detuvo: " + e);
        }
    }

    private void convert(long packed) {
        int cx = WorldScan.unpackX(packed);
        int cz = WorldScan.unpackZ(packed);
        Map<String, Object> root;
        try {
            openRegion(Math.floorDiv(cx, 32), Math.floorDiv(cz, 32));
            root = Anvil.readChunk(region, Math.floorMod(cx, 32), Math.floorMod(cz, 32));
        } catch (IOException | RuntimeException e) {
            skipped++;
            return;
        }
        if (root == null) {
            skipped++;
            return;
        }
        RegionEditor.prepareChunk(level, cx, cz);
        writer.chunkX = cx;
        writer.chunkZ = cz;
        Anvil.decode(root, writer);
        try {
            level.getProvider().saveChunk(cx, cz);
        } catch (RuntimeException e) {
            failed[0]++;
        }
        // Se descarga para no acumular el mundo entero en memoria; ya quedó guardado.
        level.getProvider().unloadChunk(cx, cz, true);
        converted++;
    }

    private void openRegion(int rx, int rz) throws IOException {
        if (region != null && regionX == rx && regionZ == rz) {
            return;
        }
        closeRegion();
        region = new RandomAccessFile(new File(regionDir, "r." + rx + "." + rz + ".mca"), "r");
        regionX = rx;
        regionZ = rz;
    }

    private void closeRegion() {
        if (region == null) {
            return;
        }
        try {
            region.close();
        } catch (IOException ignored) {
            // Solo lectura: nada que perder al cerrar.
        }
        region = null;
    }

    private void finish(String error) {
        closeRegion();
        if (handler != null) {
            handler.cancel();
        }
        ACTIVE.remove(source);
        if (error != null) {
            sender.sendMessage(Commands.ERR + error);
            return;
        }
        sender.sendMessage(Commands.OK + "Mundo " + target + " listo: " + Commands.fmt(converted) + " chunks convertidos, "
                + skipped + " no se pudieron leer, " + Commands.fmt(failed[0]) + " bloques no se pudieron colocar.");
        if (!unknown.isEmpty()) {
            sender.sendMessage(Commands.OK + "Bloques sin equivalente en PNX, puestos como " + UNKNOWN_BLOCK + ": "
                    + topUnknown());
        }
        sender.sendMessage(Commands.OK + "Teletransportate con /mv tp " + target + ".");
    }

    private String topUnknown() {
        List<Map.Entry<String, Long>> entries = new ArrayList<>(unknown.entrySet());
        entries.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.min(TOP_UNKNOWN, entries.size()); i++) {
            if (i > 0) {
                out.append(", ");
            }
            out.append(entries.get(i).getKey()).append(" x").append(Commands.fmt(entries.get(i).getValue()));
        }
        if (entries.size() > TOP_UNKNOWN) {
            out.append(" y ").append(entries.size() - TOP_UNKNOWN).append(" más");
        }
        return out.toString();
    }

    /** Recibe los bloques de un chunk y los escribe en el mundo PNX de destino. */
    private final class Writer implements Anvil.Sink {
        int chunkX;
        int chunkZ;

        @Override
        public void place(int x, int y, int z, Block block) {
            if (!level.isYInRange(y)) {
                failed[0]++;
                return;
            }
            try {
                level.setBlock(chunkX * 16 + x, y, chunkZ * 16 + z, block.clone(), false, false);
            } catch (RuntimeException e) {
                failed[0]++;
            }
        }

        @Override
        public Block fallback() {
            return fallbackBlock;
        }

        @Override
        public void unknown(String key) {
            unknown.merge(key, 1L, Long::sum);
        }
    }
}
