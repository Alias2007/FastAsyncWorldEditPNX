package com.fastasyncworldedit.pnx;

import org.powernukkitx.block.Block;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Esquemas guardados en disco.
 *
 * <p>Formato propio de FAWE-PNX (no es el formato .schem de WorldEdit): un archivo GZIP con cabecera
 * "FAWE", tamaño, desplazamiento, paleta de ids de bloque y un índice por celda. Solo guarda el id
 * del bloque, no sus estados (orientación, etc.).</p>
 */
public final class Schematics {

    public static final String EXTENSION = ".fawe";

    private static final String FOLDER = "schematics";
    private static final int MAGIC = 0x46415745; // "FAWE"
    private static final int VERSION = 1;
    private static final int MAX_PALETTE = 65_536;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private Schematics() {
    }

    public static boolean isValidName(String name) {
        return NAME.matcher(name).matches();
    }

    /** Carpeta donde se guardan los esquemas, dentro de la carpeta del plugin. */
    public static Path folder(File pluginDataFolder) {
        return new File(pluginDataFolder, FOLDER).toPath();
    }

    public static Path file(File pluginDataFolder, String name) {
        return folder(pluginDataFolder).resolve(name + EXTENSION);
    }

    /** Nombres de los esquemas guardados, ordenados. */
    public static List<String> list(File pluginDataFolder) throws IOException {
        Path dir = folder(pluginDataFolder);
        List<String> names = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return names;
        }
        try (var stream = Files.list(dir)) {
            stream.map(p -> p.getFileName().toString())
                    .filter(n -> n.endsWith(EXTENSION))
                    .map(n -> n.substring(0, n.length() - EXTENSION.length()))
                    .sorted()
                    .forEach(names::add);
        }
        return names;
    }

    public static void save(Path file, Clipboard.Clip clip) throws IOException {
        Files.createDirectories(file.getParent());
        Map<String, Integer> palette = new LinkedHashMap<>();
        int[] indices = new int[clip.blocks().length];
        for (int i = 0; i < indices.length; i++) {
            Block block = clip.blocks()[i];
            if (block == null) {
                indices[i] = -1;
                continue;
            }
            String id = block.getId();
            Integer index = palette.get(id);
            if (index == null) {
                index = palette.size();
                palette.put(id, index);
            }
            indices[i] = index;
        }
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                new GZIPOutputStream(Files.newOutputStream(file))))) {
            out.writeInt(MAGIC);
            out.writeShort(VERSION);
            out.writeInt(clip.sizeX());
            out.writeInt(clip.sizeY());
            out.writeInt(clip.sizeZ());
            out.writeInt(clip.offX());
            out.writeInt(clip.offY());
            out.writeInt(clip.offZ());
            out.writeInt(palette.size());
            for (String id : palette.keySet()) {
                out.writeUTF(id);
            }
            for (int index : indices) {
                out.writeInt(index);
            }
        }
    }

    /**
     * Carga un esquema. Los ids que PNX no reconoce se cargan como celdas vacías (null),
     * que //paste omite.
     */
    public static Clipboard.Clip load(Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(Files.newInputStream(file))))) {
            if (in.readInt() != MAGIC) {
                throw new IOException("el archivo no es un esquema de FAWE");
            }
            int version = in.readShort();
            if (version != VERSION) {
                throw new IOException("versión de esquema no soportada: " + version);
            }
            int sx = in.readInt();
            int sy = in.readInt();
            int sz = in.readInt();
            int offX = in.readInt();
            int offY = in.readInt();
            int offZ = in.readInt();
            if (sx <= 0 || sy <= 0 || sz <= 0) {
                throw new IOException("tamaño inválido");
            }
            long volume = (long) sx * sy * sz;
            if (volume > RegionEditor.MAX_VOLUME) {
                throw new IOException("el esquema tiene " + volume + " bloques; el máximo es " + RegionEditor.MAX_VOLUME);
            }

            int paletteSize = in.readInt();
            if (paletteSize < 0 || paletteSize > MAX_PALETTE) {
                throw new IOException("paleta inválida");
            }
            Block[] palette = new Block[paletteSize];
            for (int i = 0; i < paletteSize; i++) {
                palette[i] = RegionEditor.resolve(in.readUTF());
            }

            Block[] blocks = new Block[(int) volume];
            for (int i = 0; i < blocks.length; i++) {
                int index = in.readInt();
                if (index == -1) {
                    continue;
                }
                if (index < 0 || index >= paletteSize) {
                    throw new IOException("índice de paleta fuera de rango");
                }
                Block template = palette[index];
                blocks[i] = template == null ? null : template.clone();
            }
            return new Clipboard.Clip(sx, sy, sz, offX, offY, offZ, blocks);
        }
    }
}
