package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.Actor;
import com.fastasyncworldedit.pnx.platform.Blk;
import com.fastasyncworldedit.pnx.platform.ChunkStore;
import com.fastasyncworldedit.pnx.platform.Host;
import com.fastasyncworldedit.pnx.platform.Platform;
import com.fastasyncworldedit.pnx.platform.Scheduler;
import com.fastasyncworldedit.pnx.platform.World;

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
 *     <li>Bedrock (carpeta db/, LevelDB): se carga el mundo tal cual; el servidor lee cada chunk al entrar, así que
 *     nada se pierde ni se convierte. Se cuenta cuántos chunks guardados tiene para confirmarlo.</li>
 *     <li>Java (carpeta region/ con archivos .mca): se crea un mundo nuevo, &lt;mundo&gt;_pnx, y los chunks se
 *     convierten de a poco por tick. El mundo Java original no se toca.</li>
 * </ul>
 */
public final class WorldLoad {

    /** Sufijo del mundo nuevo que sale de convertir un mundo Java. */
    static final String SUFFIX = "_pnx";
    /** Bloque que reemplaza a los que no tienen equivalente en el servidor: el mismo que //fixblock. */
    private static final String UNKNOWN_BLOCK = RegionEditor.DEFAULT_FIX_BLOCK;
    private static final int TOP_UNKNOWN = 5;

    private static final Set<String> ACTIVE = new HashSet<>();

    /** Punto de entrada de /mv load &lt;mundo&gt;. */
    static void start(Actor sender, String name) {
        Host host = Platform.host();
        File world = new File(host.dataFolder(), "worlds/" + name);
        if (new File(world, "db").isDirectory()) {
            loadBedrock(sender, host, name);
            return;
        }
        File region = new File(world, "region");
        File[] files = region.listFiles((dir, file) -> file.endsWith(".mca"));
        if (files != null && files.length > 0) {
            convertJava(sender, host, name, region);
            return;
        }
        sender.send(Commands.ERR + "No encontré el mundo " + name + " en worlds/: no tiene db/ (Bedrock) ni "
                + "region/*.mca (Java).");
    }

    private static void loadBedrock(Actor sender, Host host, String name) {
        if (host.world(name) == null) {
            host.loadWorld(name);
        }
        World level = host.world(name);
        if (level == null) {
            sender.send(Commands.ERR + "No se pudo cargar el mundo " + name + ".");
            return;
        }
        long[][] listed = new long[1][];
        String[] error = new String[1];
        host.scheduler().async(() -> {
            try {
                listed[0] = level.chunks().stored();
            } catch (Exception e) {
                error[0] = e.toString();
            }
        }, () -> {
            if (error[0] != null) {
                sender.send(Commands.OK + "Mundo " + name + " cargado. No pude contar sus chunks: " + error[0]);
                return;
            }
            sender.send(Commands.OK + "Mundo " + name + " cargado con " + Commands.fmt(listed[0].length)
                    + " chunks guardados. Teletransportate con /mv tp " + name + ".");
        });
    }

    private static void convertJava(Actor sender, Host host, String name, File regionDir) {
        String target = name + SUFFIX;
        if (!Worlds.validName(target) || host.world(target) != null
                || new File(host.dataFolder(), "worlds/" + target).exists()) {
            sender.send(Commands.ERR + "Ya existe el mundo " + target + ". Usá /mv tp " + target + ".");
            return;
        }
        if (!ACTIVE.add(name)) {
            sender.send(Commands.ERR + "Ya hay una conversión en curso del mundo " + name + ".");
            return;
        }
        String error = Worlds.create(target, "minecraft:air", false);
        World level = host.world(target);
        if (error != null || level == null) {
            ACTIVE.remove(name);
            sender.send(Commands.ERR + (error != null ? error : "No se pudo cargar " + target + "."));
            return;
        }
        sender.send(Commands.OK + "Convirtiendo " + name + " a un mundo nuevo " + target + ": listando chunks...");
        long[][] listed = new long[1][];
        String[] listError = new String[1];
        host.scheduler().async(() -> {
            try {
                listed[0] = listJavaChunks(regionDir);
            } catch (IOException | RuntimeException e) {
                listError[0] = e.toString();
            }
        }, () -> {
            if (listError[0] != null) {
                ACTIVE.remove(name);
                sender.send(Commands.ERR + "No se pudo leer " + name + ": " + listError[0]);
                return;
            }
            WorldLoad job = new WorldLoad(sender, name, target, level, regionDir, listed[0]);
            sender.send(Commands.OK + "Convirtiendo " + Commands.fmt(listed[0].length) + " chunks de " + name
                    + "...");
            job.handle = host.scheduler().repeat(job::tick);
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

    private final Actor sender;
    private final String source;
    private final String target;
    private final World level;
    private final ChunkStore chunks;
    private final File regionDir;
    private final long[] found;
    private final Blk fallbackBlock;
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
    private Scheduler.TaskHandle handle;

    private WorldLoad(Actor sender, String source, String target, World level, File regionDir, long[] found) {
        this.sender = sender;
        this.source = source;
        this.target = target;
        this.level = level;
        this.chunks = level.chunks();
        this.regionDir = regionDir;
        this.found = found;
        this.fallbackBlock = RegionEditor.resolve(UNKNOWN_BLOCK);
    }

    /** Convierte chunks hasta agotar el presupuesto del tick (al menos uno). */
    private void tick() {
        try {
            long deadline = System.nanoTime() + WorldScan.TICK_BUDGET_NANOS;
            while (next < found.length && System.nanoTime() < deadline) {
                convert(found[next]);
                next++;
            }
            if (next >= found.length) {
                finish(null);
                return;
            }
            long now = System.nanoTime();
            if (now - lastReport >= WorldScan.PROGRESS_EVERY_NANOS) {
                lastReport = now;
                long percent = (long) next * 100 / found.length;
                sender.send(Commands.OK + "Convirtiendo " + next + " de " + found.length + " chunks (" + percent
                        + "%).");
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
        level.prepareChunk(cx, cz);
        writer.chunkX = cx;
        writer.chunkZ = cz;
        Anvil.decode(root, writer);
        try {
            chunks.save(cx, cz);
        } catch (RuntimeException e) {
            failed[0]++;
        }
        // Se descarga para no acumular el mundo entero en memoria; ya quedó guardado.
        chunks.unload(cx, cz, true);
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
        if (handle != null) {
            handle.cancel();
        }
        ACTIVE.remove(source);
        if (error != null) {
            sender.send(Commands.ERR + error);
            return;
        }
        sender.send(Commands.OK + "Mundo " + target + " listo: " + Commands.fmt(converted) + " chunks convertidos, "
                + skipped + " no se pudieron leer, " + Commands.fmt(failed[0]) + " bloques no se pudieron colocar.");
        if (!unknown.isEmpty()) {
            sender.send(Commands.OK + "Bloques sin equivalente en el servidor, puestos como " + UNKNOWN_BLOCK + ": "
                    + topUnknown());
        }
        sender.send(Commands.OK + "Teletransportate con /mv tp " + target + ".");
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

    /** Recibe los bloques de un chunk y los escribe en el mundo de destino. */
    private final class Writer implements Anvil.Sink {
        int chunkX;
        int chunkZ;

        @Override
        public void place(int x, int y, int z, Blk block) {
            if (!level.inYRange(y)) {
                failed[0]++;
                return;
            }
            try {
                if (!level.setBlock(chunkX * 16 + x, y, chunkZ * 16 + z, block)) {
                    failed[0]++;
                }
            } catch (RuntimeException e) {
                failed[0]++;
            }
        }

        @Override
        public Blk fallback() {
            return fallbackBlock;
        }

        @Override
        public void unknown(String key) {
            unknown.merge(key, 1L, Long::sum);
        }
    }
}
