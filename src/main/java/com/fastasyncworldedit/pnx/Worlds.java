package com.fastasyncworldedit.pnx;

import org.powernukkitx.Server;
import org.powernukkitx.block.Block;
import org.powernukkitx.level.DimensionEnum;
import org.powernukkitx.level.Level;
import org.powernukkitx.level.format.LevelConfig;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/** Creación de mundos vacíos para {@code /mv create <nombre> void [bloque]}. */
final class Worlds {

    /** Bloque que se deja en el centro si no se indica otro. */
    static final String DEFAULT_BLOCK = "minecraft:stone";
    /** Altura a la que queda el bloque del centro (x = 0, z = 0). */
    static final int CENTER_Y = 64;

    private Worlds() {
    }

    /** Argumentos ya interpretados: si {@code error} no es null, el comando no debe continuar. */
    record Request(String name, String block, String error) {
    }

    /**
     * Interpreta {@code create <nombre> void [bloque]}. Solo se admite el generador void.
     *
     * @param args argumentos del comando, sin el nombre del comando
     */
    static Request parse(String[] args) {
        String usage = "Uso: /mv create <nombre> void [bloque]";
        if (args.length < 3 || args.length > 4 || !"create".equalsIgnoreCase(args[0])) {
            return new Request(null, null, usage);
        }
        String name = args[1];
        if (name.isBlank() || name.contains("/") || name.contains("\\") || name.contains("..")) {
            return new Request(null, null, "Nombre de mundo no válido: " + name);
        }
        if (!"void".equalsIgnoreCase(args[2])) {
            return new Request(null, null, "Solo se admite el generador void (recibido: " + args[2] + ").");
        }
        String block = args.length == 4 ? args[3] : DEFAULT_BLOCK;
        return new Request(name, block, null);
    }

    /**
     * Crea el mundo vacío y deja un bloque en x = 0, y = {@link #CENTER_Y}, z = 0.
     *
     * @return null si se creó, o el mensaje de error
     */
    static String createVoid(String name, String blockInput) {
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
        level.setBlock(0, CENTER_Y, 0, block, true, false);
        return null;
    }
}
