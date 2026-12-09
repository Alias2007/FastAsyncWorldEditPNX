package com.fastasyncworldedit.pnx;

import org.powernukkitx.Server;
import org.powernukkitx.block.Block;
import org.powernukkitx.level.DimensionEnum;
import org.powernukkitx.level.Level;
import org.powernukkitx.level.format.LevelConfig;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/** Creación de mundos vacíos: {@code /mv create <nombre> void [bloque]} y {@code trapping chunk}. */
final class Worlds {

    /** Bloque que se deja en el centro si no se indica otro. */
    static final String DEFAULT_BLOCK = "minecraft:stone";
    /** Altura a la que queda el bloque del centro (x = 0, z = 0). */
    static final int CENTER_Y = 64;
    /** Bloque del chunk completo por defecto: la capa de bedrock del fondo. */
    static final String FULL_CHUNK_BLOCK = "minecraft:bedrock";
    /** Altura mínima del mundo (overworld) y última altura que llena el chunk completo. */
    static final int MIN_Y = -64;
    static final int FULL_CHUNK_TOP_Y = -1;

    private Worlds() {
    }

    /**
     * Argumentos ya interpretados: si {@code error} no es null, el comando no debe continuar.
     * {@code fullChunk} indica el generador {@code trapping chunk}: el chunk (0, 0) entero lleno del bloque.
     */
    record Request(String name, String block, boolean fullChunk, String error) {
    }

    /**
     * Interpreta {@code create <nombre> void [bloque]} o {@code create <nombre> trapping chunk [bloque]}.
     * Ambos usan el generador void; el segundo además llena el chunk (0, 0).
     *
     * @param args argumentos del comando, sin el nombre del comando
     */
    static Request parse(String[] args) {
        String usage = "Uso: /mv create <nombre> void [bloque] | /mv create <nombre> trapping chunk [bloque]";
        if (args.length < 3 || args.length > 5 || !"create".equalsIgnoreCase(args[0])) {
            return new Request(null, null, false, usage);
        }
        String name = args[1];
        if (!validName(name)) {
            return new Request(null, null, false, "Nombre de mundo no válido: " + name);
        }
        boolean fullChunk = "trapping".equalsIgnoreCase(args[2]) && args.length >= 4
                && "chunk".equalsIgnoreCase(args[3]);
        int blockAt;
        if (fullChunk) {
            blockAt = 4;
        } else if ("void".equalsIgnoreCase(args[2])) {
            blockAt = 3;
        } else {
            return new Request(null, null, false,
                    "Generador no válido (recibido: " + args[2] + "). Use void o trapping chunk.");
        }
        if (args.length > blockAt + 1) {
            return new Request(null, null, false, usage);
        }
        String block = args.length > blockAt ? args[blockAt] : (fullChunk ? FULL_CHUNK_BLOCK : DEFAULT_BLOCK);
        return new Request(name, block, fullChunk, null);
    }

    /** Nombre usable como carpeta dentro de worlds/: sin separadores de ruta ni "..". */
    static boolean validName(String name) {
        return name != null && !name.isBlank() && !name.contains("/") && !name.contains("\\") && !name.contains("..");
    }

    /**
     * Crea el mundo vacío y deja un bloque en x = 0, y = {@link #CENTER_Y}, z = 0.
     *
     * @return null si se creó, o el mensaje de error
     */
    static String createVoid(String name, String blockInput) {
        return create(name, blockInput, false);
    }

    /**
     * Crea el mundo vacío. Con {@code fullChunk} llena el chunk (0, 0) desde y = {@link #MIN_Y} hasta
     * {@link #FULL_CHUNK_TOP_Y}; si no, deja solo un bloque en el centro.
     *
     * @return null si se creó, o el mensaje de error
     */
    static String create(String name, String blockInput, boolean fullChunk) {
        Block block = RegionEditor.resolve(blockInput);
        if (block == null) {
            return "No existe el bloque " + blockInput + ".";
        }
        Server server = Server.getInstance();
        if (server.getLevelByName(name) != null
                || new File(server.getDataPath(), "worlds/" + name).exists()) {
            return "Ya existe un mundo llamado " + name + ".";
        }
        Map<Integer, LevelConfig.GeneratorConfig> generators = new HashMap<>(1);
        generators.put(0, new LevelConfig.GeneratorConfig("void", 0L, false,
                LevelConfig.AntiXrayMode.LOW, true, DimensionEnum.OVERWORLD.getDimensionData(), Map.of()));
        if (!server.generateLevel(name, new LevelConfig("leveldb", true, generators))) {
            return "No se pudo crear el mundo " + name + ".";
        }
        Level level = server.getLevelByName(name);
        if (level == null) {
            return "El mundo " + name + " se creó, pero no se pudo cargar.";
        }
        if (fullChunk) {
            return fillChunk(level, block);
        }
        level.setBlock(0, CENTER_Y, 0, block, true, false);
        return null;
    }

    /**
     * Llena el chunk (0, 0), x 0..15, z 0..15, de y = {@link #MIN_Y} a {@link #FULL_CHUNK_TOP_Y}.
     *
     * @return null si todos los bloques se colocaron, o el aviso con la cantidad que falló
     */
    private static String fillChunk(Level level, Block block) {
        RegionEditor.prepareChunk(level, 0, 0);
        long[] failed = new long[1];
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = MIN_Y; y <= FULL_CHUNK_TOP_Y; y++) {
                    RegionEditor.placeAt(level, x, y, z, block, failed);
                }
            }
        }
        return failed[0] == 0 ? null
                : "El mundo se creó, pero " + failed[0] + " bloques del chunk no se pudieron colocar.";
    }
}
