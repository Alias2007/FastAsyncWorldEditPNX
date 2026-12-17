package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.*;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Bloques cambiados y su contenido anterior, para poder deshacer una operación.
 *
 * <p>Las operaciones normales viven en memoria. Las operaciones por lotes (posiciones únicas) pasan a un
 * archivo temporal cuando superan {@link #SPILL_THRESHOLD} cambios. En el archivo cada cambio ocupa
 * 20 bytes (incluida la capa) y los bloques se guardan en una paleta en memoria, así que deshacer una operación de cientos
 * de millones de bloques no necesita cientos de millones de objetos en la RAM.</p>
 */
public final class ChangeLog implements Iterable<RegionEditor.Change> {

    /** Cambios que se guardan en memoria antes de pasar a disco (solo registros con posiciones únicas). */
    public static final int SPILL_THRESHOLD = 250_000;

    private static final int RECORD_BYTES = 20;
    private static final int BUFFER_BYTES = 1 << 16;

    private final boolean unique;
    private final List<RegionEditor.Change> memory = new ArrayList<>();
    private final List<Blk> palette = new ArrayList<>();
    private final Map<Long, Integer> paletteIndex = new HashMap<>();
    private long lastKey = Long.MIN_VALUE;
    private int lastIndex = -1;
    private Path file;
    private DataOutputStream writer;
    private long diskCount;
    private boolean sealed;

    /** Registro normal: puede tener posiciones repetidas y siempre vive en memoria. */
    public ChangeLog() {
        this(false);
    }

    /**
     * @param unique true si ninguna posición aparece dos veces. Solo así el registro puede pasar a disco y
     *               restaurarse en orden directo.
     */
    public ChangeLog(boolean unique) {
        this.unique = unique;
    }

    public boolean unique() {
        return unique;
    }

    public void add(RegionEditor.Change change) {
        if (sealed) {
            throw new IllegalStateException("El registro de cambios ya está cerrado.");
        }
        if (writer != null) {
            writeRecordSafely(change);
            return;
        }
        memory.add(change);
        if (unique && memory.size() >= SPILL_THRESHOLD) {
            spill();
        }
    }

    /** Registro con los cambios dados, en ese orden. */
    public static ChangeLog of(RegionEditor.Change... changes) {
        return new ChangeLog().addAll(java.util.Arrays.asList(changes));
    }

    public ChangeLog addAll(Iterable<RegionEditor.Change> changes) {
        for (RegionEditor.Change change : changes) {
            add(change);
        }
        return this;
    }

    /** Número total de cambios, estén en memoria o en disco. */
    public long count() {
        return memory.size() + diskCount;
    }

    /** Como {@link #count()}, limitado a Integer.MAX_VALUE. */
    public int size() {
        return (int) Math.min(count(), Integer.MAX_VALUE);
    }

    /** Cambios que ocupan memoria. */
    public int inMemory() {
        return memory.size();
    }

    /** Bytes ocupados en disco por este registro. */
    public long diskBytes() {
        return (long) diskCount * RECORD_BYTES;
    }

    /** Cierra la escritura en disco. Después ya no se pueden añadir cambios. */
    public void seal() {
        sealed = true;
        if (writer != null) {
            try {
                writer.close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            writer = null;
        }
    }

    /** Borra los cambios y el archivo temporal, si lo hay. */
    public void discard() {
        if (writer != null) {
            try {
                writer.close();
            } catch (IOException ignored) {
                // Se borra el archivo de todos modos.
            }
            writer = null;
        }
        if (file != null) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // Un archivo temporal que no se borra se elimina al cerrar la JVM.
            }
            file = null;
        }
        memory.clear();
        palette.clear();
        paletteIndex.clear();
        lastKey = Long.MIN_VALUE;
        lastIndex = -1;
        diskCount = 0;
        sealed = true;
    }

    /**
     * Orden para restaurar. Si las posiciones pueden repetirse, se recorre al revés para que quede el
     * estado original del primer cambio.
     */
    public Iterator<RegionEditor.Change> restoreOrder() {
        if (file != null || unique) {
            return iterator();
        }
        return reversed();
    }

    /** Recorrido en el orden en que se guardaron los cambios. */
    @Override
    public Iterator<RegionEditor.Change> iterator() {
        if (writer != null) {
            seal();
        }
        if (file == null) {
            return memory.iterator();
        }
        return new DiskIterator();
    }

    private Iterator<RegionEditor.Change> reversed() {
        return new Iterator<>() {
            private int index = memory.size() - 1;

            @Override
            public boolean hasNext() {
                return index >= 0;
            }

            @Override
            public RegionEditor.Change next() {
                if (index < 0) {
                    throw new NoSuchElementException();
                }
                return memory.get(index--);
            }
        };
    }

    /** Bytes en disco por cambio: cuatro enteros de posición, la capa y el índice de paleta. */
    public static final long BYTES_PER_CHANGE = 20L;

    /**
     * Carpeta donde se guardan los archivos de //undo: dentro de la carpeta del plugin (suele tener más
     * espacio que /tmp). Si no está disponible, se usa la carpeta temporal del sistema.
     */
    static Path spillDirectory() throws IOException {
        Path dir = null;
        try {
            dir = Path.of(Platform.host().pluginFolder(), "undo");
            Files.createDirectories(dir);
        } catch (RuntimeException | IOException ignored) {
            dir = null;
        }
        return dir;
    }

    /**
     * Comprueba que hay espacio para guardar el //undo de una operación antes de empezar a cambiar el mundo.
     * Si no lo hay, la operación se corta al principio y el mundo queda como estaba.
     *
     * @throws IOException si no hay espacio suficiente
     */
    public static void checkUndoSpace(long changes) throws IOException {
        Path dir = spillDirectory();
        if (dir == null) {
            dir = Path.of(System.getProperty("java.io.tmpdir"));
        }
        long needed = changes * BYTES_PER_CHANGE;
        long usable = Files.getFileStore(dir).getUsableSpace();
        if (usable < needed + needed / 10) {
            throw new IOException("el //undo de " + changes + " bloques necesita unos " + (needed >> 20)
                    + " MB libres en " + dir + " y solo hay " + (usable >> 20) + " MB");
        }
    }

    private void spill() {
        try {
            Path dir = spillDirectory();
            file = dir == null ? Files.createTempFile("fawe-undo-", ".bin")
                    : Files.createTempFile(dir, "fawe-undo-", ".bin");
            file.toFile().deleteOnExit();
            writer = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file), BUFFER_BYTES));
            for (RegionEditor.Change change : memory) {
                writeRecord(change);
            }
            memory.clear();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writeRecordSafely(RegionEditor.Change change) {
        try {
            writeRecord(change);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writeRecord(RegionEditor.Change change) throws IOException {
        int index = -1;
        Blk before = change.before();
        if (before != null) {
            long key = ((long) before.runtimeKey() << 32) ^ (Objects.hashCode(before.id()) & 0xFFFFFFFFL);
            if (key == lastKey) {
                index = lastIndex;
            } else {
                Integer found = paletteIndex.get(key);
                if (found == null) {
                    found = palette.size();
                    palette.add(before);
                    paletteIndex.put(key, found);
                }
                index = found;
                lastKey = key;
                lastIndex = index;
            }
        }
        writer.writeInt(change.x());
        writer.writeInt(change.y());
        writer.writeInt(change.z());
        writer.writeInt(change.layer());
        writer.writeInt(index);
        diskCount++;
    }

    /** Lee los cambios del archivo temporal en orden. Cierra el archivo al llegar al final o con close(). */
    private final class DiskIterator implements Iterator<RegionEditor.Change>, AutoCloseable {
        private DataInputStream in;
        private long read;

        DiskIterator() {
            try {
                in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), BUFFER_BYTES));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public boolean hasNext() {
            if (read < diskCount && in != null) {
                return true;
            }
            close();
            return false;
        }

        @Override
        public RegionEditor.Change next() {
            if (!hasNext()) {
                throw new NoSuchElementException();
            }
            try {
                int x = in.readInt();
                int y = in.readInt();
                int z = in.readInt();
                int layer = in.readInt();
                int index = in.readInt();
                read++;
                return new RegionEditor.Change(x, y, z, layer, index < 0 ? null : palette.get(index));
            } catch (IOException e) {
                close();
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public void close() {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // Nada que hacer si el archivo ya no se puede cerrar.
                }
                in = null;
            }
        }
    }
}
