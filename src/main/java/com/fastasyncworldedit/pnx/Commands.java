package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.RegionEditor.Edit;
import com.fastasyncworldedit.pnx.Selections.Point;
import com.fastasyncworldedit.pnx.Selections.Region;
import com.fastasyncworldedit.pnx.platform.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Comandos del plugin. Mensajes en español.
 * Los comandos se registran con el prefijo "fawe". Su nombre empieza por "/", porque el servidor quita una "/" del mensaje (//set llega como /set).
 */
public final class Commands {

    static final String OK = "§a[FAWE] §r";
    static final String ERR = "§c[FAWE] §r";
    private static final String BUSY = "Ya tienes una operación por lotes en curso. Usa //cancel para detenerla.";

    /** Diagnóstico: muestra cómo se leen pos1 y pos2 de tu selección, y cuántos bloques rotos hay dentro. */
    public static final class DebugBlockCommand extends CommandBase {
        public DebugBlockCommand() {
            super("/fawedebug", "Muestra cómo lee FAWE pos1 y pos2, y los bloques rotos de la selección",
                    "//fawedebug");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Optional<Point> pos1 = Selections.getPos1(player.name());
            Optional<Point> pos2 = Selections.getPos2(player.name());
            if (pos1.isEmpty() || pos2.isEmpty()) {
                sendError(sender, "Define pos1 y pos2 primero (con //pos1, //pos2 o el hacha).");
                return true;
            }
            debugPoint(sender, "pos1", pos1.get());
            debugPoint(sender, "pos2", pos2.get());

            Optional<Region> region = Selections.region(player.name());
            if (region.isEmpty()) {
                sendError(sender, "pos1 y pos2 deben estar en el mismo mundo.");
                return true;
            }
            try {
                Map<String, Long> broken = RegionEditor.scanBroken(region.get());
                if (broken.isEmpty()) {
                    sender.send(OK + "Bloques rotos en la selección: ninguno.");
                }
                for (Map.Entry<String, Long> entry : broken.entrySet()) {
                    sender.send(OK + "Roto en la selección: " + entry.getKey() + " x" + fmt(entry.getValue()));
                }
            } catch (RuntimeException e) {
                sendError(sender, "No se pudo escanear la selección: " + e.getMessage());
            }
            return true;
        }

        private static void debugPoint(Actor sender, String label, Point p) {
            World world = p.level();
            sender.send(OK + label + " (" + p.x() + ", " + p.y() + ", " + p.z() + ")");
            for (int layer = 0; layer <= world.maxBlockLayer(); layer++) {
                Blk blk;
                try {
                    blk = world.block(p.x(), p.y(), p.z(), layer);
                } catch (RuntimeException e) {
                    sender.send(ERR + "  capa " + layer + ": error al leer: " + e);
                    continue;
                }
                if (blk == null) {
                    sender.send(OK + "  capa " + layer + ": sin bloque (null)");
                    continue;
                }
                sender.send(OK + "  capa " + layer + ": id=" + blk.id() + " diagnostico=" + blk.diagnosticId()
                        + " desconocido=" + blk.unknown() + " roto=" + RegionEditor.isBroken(blk));
                String debug = world.debugBlock(p.x(), p.y(), p.z(), layer);
                if (debug != null) {
                    for (String line : debug.split("\n")) {
                        sender.send(OK + "    " + line);
                    }
                }
            }
        }
    }

    private Commands() {
    }

    /** Lista de comandos que registra el plugin, en orden. */
    public static List<Cmd> all() {
        return List.of(
                new Pos1Command(), new Pos2Command(), new SizeCommand(),
                new SetCommand(), new ReplaceCommand(), new WallsCommand(), new CountCommand(),
                new FixBlockCommand(), new WorldFixCommand(), new MvCommand(),
                new CopyCommand(), new CutCommand(), new PasteCommand(), new UndoCommand(),
                new SchemCommand("schem"), new SchemCommand("schematic"),
                new WandCommand(), new BrushCommand(),
                new ShapeCommand("sphere", Brush.Shape.SPHERE), new ShapeCommand("cyl", Brush.Shape.CYLINDER),
                new HollowCommand(), new FlipCommand(), new UpCommand(), new SymmetryCommand(),
                new MoveCommand(), new StackCommand(), new OverlayCommand(), new RedoCommand(),
                new DistrCommand(), new RemoveAboveCommand(), new RemoveBelowCommand(), new DrainCommand(),
                new NaturalizeCommand(), new FillCommand(), new GreenCommand(),
                new ExpandCommand(false), new ExpandCommand(true), new ShiftCommand(), new DeselCommand(),
                new CenterCommand(), new FacesCommand(), new LineCommand(),
                new ReplaceNearCommand(), new RotateCommand(), new FlipClipCommand(), new ClearClipboardCommand(),
                new ExtinguishCommand(), new SnowCommand(), new SmoothCommand(),
                new PyramidCommand(), new ThawCommand(), new ClearHistoryCommand(),
                new HollowShapeCommand("hsphere", Brush.Shape.SPHERE), new HollowShapeCommand("hcyl", Brush.Shape.CYLINDER),
                new ConeCommand(), new OutlineCommand(), new TorusCommand(), new RemoveNearCommand(),
                new PlayerShapeCommand("cube", "Cubo sólido centrado en tu posición", 3, 30,
                        "bloques de cubo", RegionEditor::cube),
                new PlayerShapeCommand("hcube", "Cubo hueco centrado en tu posición", 3, 30,
                        "bloques de cubo hueco", RegionEditor::hollowCube),
                new PlayerShapeCommand("dome", "Cúpula sólida sobre tu posición", 5, 30,
                        "bloques de cúpula", RegionEditor::dome),
                new PlayerShapeCommand("ring", "Anillo plano a tu altura, centrado en ti (grosor 1)", 5, 30,
                        "bloques de anillo", (level, x, y, z, r, block) -> RegionEditor.ring(level, x, y, z, r, 1, block)),
                new PlayerShapeCommand("hpyramid", "Pirámide hueca centrada en tu posición", 5, 30,
                        "bloques de pirámide hueca", RegionEditor::hollowPyramid),
                new EraseCommand(), new LayerCommand(true), new LayerCommand(false), new ItemIdCommand(), new CancelCommand(),
                new ScatterCommand(), new InfoCommand(), new DebugBlockCommand(),
                new FaweHelpCommand()
        );
    }

    // ---------- utilidades ----------

    private static PlayerRef requirePlayer(Actor sender) {
        PlayerRef player = sender.player();
        if (player == null) {
            sender.send(ERR + "Este comando solo puede usarlo un jugador.");
        }
        return player;
    }

    private static Optional<Region> requireRegion(Actor sender, PlayerRef player) {
        Optional<Region> region = Selections.region(player.name());
        if (region.isEmpty()) {
            sender.send(ERR + "Define pos1 y pos2 en el mismo mundo primero (//pos1 y //pos2).");
        }
        return region;
    }

    static String fmt(long n) {
        return String.format("%,d", n);
    }

    private static void sendError(Actor sender, String message) {
        sender.send(ERR + message);
    }

    /** Error no previsto: se avisa al jugador y se deja el detalle en la consola del servidor. */
    private static void sendInternalError(Actor sender, RuntimeException e) {
        System.err.println("[FAWE] Error inesperado en un comando: " + e);
        e.printStackTrace();
        String detail = e.getMessage() == null ? "" : " - " + e.getMessage();
        sendError(sender, "Error interno (" + e.getClass().getSimpleName() + ")" + detail);
    }

    /** Aplica una operación sobre la región y la guarda en el historial. */
    private static void runEdit(Actor sender, PlayerRef player, Region region, java.util.function.Supplier<Edit> op,
            String summary) {
        if (BatchJobs.isRunning(player.name())) {
            sendError(sender, BUSY);
            return;
        }
        try {
            Edit edit = op.get();
            History.push(player.name(), edit);
            sender.send(OK + fmt(edit.changed()) + " " + summary + " (revisados " + fmt(edit.scanned()) + ")");
        } catch (IllegalArgumentException e) {
            sendError(sender, e.getMessage());
        } catch (RuntimeException e) {
            sendInternalError(sender, e);
        }
    }

    /**
     * Operaciones de más de {@link RegionEditor#MAX_VOLUME} bloques: se hacen por lotes para no bloquear el
     * servidor.
     *
     * @return true si el comando ya se encargó (se inició el lote o se rechazó)
     */
    private static boolean batchIfLarge(Actor sender, PlayerRef player, Region region,
            java.util.function.Supplier<BatchJob> job, String summary) {
        if (region.volume() <= RegionEditor.MAX_VOLUME) {
            return false;
        }
        String name = player.name();
        if (region.volume() > RegionEditor.BATCH_MAX_VOLUME) {
            sendError(sender, "La selección tiene " + fmt(region.volume()) + " bloques; el máximo es "
                    + fmt(RegionEditor.BATCH_MAX_VOLUME) + ".");
            return true;
        }
        if (BatchJobs.isRunning(name)) {
            sendError(sender, BUSY);
            return true;
        }
        BatchJobs.start(name, sender, summary, job.get(), edit -> History.push(name, edit));
        return true;
    }

    /** Restaura por lotes una operación grande. Al terminar, el resultado va a la otra pila del historial. */
    private static void startBatchRestore(Actor sender, String name, Edit edit, boolean undo) {
        BatchJobs.start(name, sender, "bloques restaurados", BatchJob.restore(edit), inverse -> {
            if (undo) {
                History.pushRedo(name, inverse);
            } else {
                History.pushUndo(name, inverse);
            }
        });
    }

    /** //cancel: detiene la operación por lotes en curso. Lo ya cambiado queda en el historial. */
    public static final class CancelCommand extends CommandBase {
        public CancelCommand() {
            super("/cancel", "Cancela la operación por lotes en curso", "//cancel");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (!BatchJobs.cancel(player.name())) {
                sendError(sender, "No tienes ninguna operación por lotes en curso.");
                return true;
            }
            sender.send(OK + "Cancelando la operación. Lo ya cambiado queda en el historial.");
            return true;
        }
    }

    // ---------- selección ----------

    public static final class Pos1Command extends CommandBase {
        public Pos1Command() {
            super("/pos1", "Marca la posición 1 en tu posición actual", "//pos1");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Point p = new Point(player.world(), player.blockX(), player.blockY(), player.blockZ());
            Selections.setPos1(player.name(), p);
            sender.send(OK + "Posición 1: " + p.x() + ", " + p.y() + ", " + p.z());
            return true;
        }
    }

    public static final class Pos2Command extends CommandBase {
        public Pos2Command() {
            super("/pos2", "Marca la posición 2 en tu posición actual", "//pos2");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Point p = new Point(player.world(), player.blockX(), player.blockY(), player.blockZ());
            Selections.setPos2(player.name(), p);
            sender.send(OK + "Posición 2: " + p.x() + ", " + p.y() + ", " + p.z());
            return true;
        }
    }

    public static final class SizeCommand extends CommandBase {
        public SizeCommand() {
            super("/size", "Muestra el tamaño y el volumen de la selección", "//size");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Region r = region.get();
            sender.send(OK + "Tamaño: " + (r.maxX() - r.minX() + 1) + " x " + (r.maxY() - r.minY() + 1)
                    + " x " + (r.maxZ() - r.minZ() + 1) + " = " + fmt(r.volume()) + " bloques");
            return true;
        }
    }

    // ---------- edición ----------

    public static final class SetCommand extends CommandBase {
        public SetCommand() {
            super("/set", "Rellena la selección con un bloque", "//set <bloque>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, "Uso: //set <bloque>");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Region target = region.get();
            if (batchIfLarge(sender, player, target, () -> BatchJob.fill(target, template),
                    "bloques cambiados a " + args[0])) {
                return true;
            }
            runEdit(sender, player, target, () -> RegionEditor.fill(target, template),
                    "bloques cambiados a " + args[0]);
            return true;
        }
    }

    public static final class ReplaceCommand extends CommandBase {
        public ReplaceCommand() {
            super("/replace", "Reemplaza bloques en la selección (máscara y patrón)",
                    "//replace [de] <a>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || args.length > 2) {
                sendError(sender, "Uso: //replace [de] <a>  (de: bloque, lista separada por comas, * o !bloque)");
                return true;
            }
            String fromSpec = args.length == 2 ? args[0] : "*";
            String toSpec = args[args.length - 1];
            Replace.Mask mask;
            Replace.BlockPattern pattern;
            try {
                mask = Replace.parseMask(fromSpec);
                pattern = Replace.parsePattern(toSpec);
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Region target = region.get();
            if (batchIfLarge(sender, player, target, () -> BatchJob.replace(target, mask, pattern),
                    "bloques reemplazados por " + toSpec)) {
                return true;
            }
            runEdit(sender, player, target, () -> RegionEditor.replaceWith(target, mask, pattern),
                    "bloques reemplazados por " + toSpec);
            return true;
        }
    }

    public static final class WallsCommand extends CommandBase {
        public WallsCommand() {
            super("/walls", "Construye las paredes laterales de la selección", "//walls <bloque>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, "Uso: //walls <bloque>");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Region target = region.get();
            if (batchIfLarge(sender, player, target, () -> BatchJob.walls(target, template),
                    "bloques puestos en las paredes con " + args[0])) {
                return true;
            }
            runEdit(sender, player, target, () -> RegionEditor.walls(target, template),
                    "bloques puestos en las paredes con " + args[0]);
            return true;
        }
    }

    public static final class CountCommand extends CommandBase {
        public CountCommand() {
            super("/count", "Cuenta los bloques de un tipo en la selección", "//count <bloque>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, "Uso: //count <bloque>");
                return true;
            }
            String id = RegionEditor.canonicalId(args[0]);
            if (id == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            try {
                sender.send(OK + fmt(RegionEditor.count(region.get(), id)) + " bloques de " + id);
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
            }
            return true;
        }
    }

    /**
     * Imprime la lista de bloques rotos con su id; para estados desconocidos también muestra el metadato.
     * Se usa tanto para la selección como para el mundo entero.
     */
    static void printBroken(Actor sender, Map<String, Long> counts) {
        if (counts.isEmpty()) {
            sender.send(OK + "No hay bloques rotos.");
            return;
        }
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        sender.send(OK + fmt(total) + " bloques rotos, de " + counts.size() + " nombres distintos:");
        List<Map.Entry<String, Long>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort(Map.Entry.<String, Long>comparingByValue().reversed()
                .thenComparing(Map.Entry.comparingByKey()));
        int shown = 0;
        for (Map.Entry<String, Long> e : sorted) {
            if (shown++ == WorldFixCommand.MAX_LINES) {
                sender.send("  ... y " + fmt(sorted.size() - WorldFixCommand.MAX_LINES) + " nombres más");
                break;
            }
            String state;
            String blockId = e.getKey();
            int diagnosticSuffix = blockId.indexOf(" [id=");
            if (diagnosticSuffix >= 0) {
                blockId = blockId.substring(0, diagnosticSuffix);
            }
            if (Platform.host().blocks().registered(blockId)) {
                state = diagnosticSuffix >= 0
                        ? "ID registrado en Nukkit-MOT; estado/meta inválido"
                        : "registrado en Nukkit-MOT";
            } else {
                String alias = LegacyNames.repairFor(blockId, Map.of());
                state = alias == null ? "no registrado en Nukkit-MOT" : "se repara como " + alias;
            }
            sender.send("  " + e.getKey() + ": " + fmt(e.getValue()) + " (" + state + ")");
        }
        sender.send("Para repararlos usa //fixblock.");
    }

    /**
     * //worldfix: lista los bloques rotos por nombre para ver qué hay que reparar. Sin argumentos analiza todo el
     * mundo del jugador; con -s, solo la selección. No cambia ningún bloque.
     */
    public static final class WorldFixCommand extends CommandBase {
        static final int MAX_LINES = 30;

        public WorldFixCommand() {
            super("/worldfix", "Analiza un mundo y lista los bloques rotos; con fix los repara (-s: solo la selección, sin fix)",
                    "//worldfix [-s] [mundo] | //worldfix [mundo] fix [bloque]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            int fixAt = -1;
            for (int i = 0; i < args.length; i++) {
                if (args[i].equals("fix")) {
                    fixAt = i;
                    break;
                }
            }
            if (fixAt >= 0) {
                return repair(sender, args, fixAt);
            }
            boolean selection = args.length > 0 && args[0].equals("-s");
            int skip = selection ? 1 : 0;
            if (args.length > skip + 1) {
                sendError(sender, "Uso: //worldfix [-s] [mundo]  o  //worldfix [mundo] fix [bloque]");
                return true;
            }
            String worldName = args.length > skip ? args[skip] : null;
            if (selection) {
                if (worldName != null) {
                    sendError(sender, "Con -s se analiza la selección del jugador, no un mundo.");
                    return true;
                }
                PlayerRef player = requirePlayer(sender);
                if (player == null) {
                    return true;
                }
                Optional<Region> region = requireRegion(sender, player);
                if (region.isEmpty()) {
                    return true;
                }
                Map<String, Long> counts;
                try {
                    counts = RegionEditor.scanBroken(region.get());
                } catch (IllegalArgumentException e) {
                    sendError(sender, e.getMessage());
                    return true;
                }
                printBroken(sender, counts);
                return true;
            }
            World level = worldFor(sender, worldName);
            if (level != null) {
                WorldScan.start(sender, level);
            }
            return true;
        }

        /** //worldfix [mundo] fix [bloque]: repara los bloques rotos de todo el mundo. */
        private boolean repair(Actor sender, String[] args, int fixAt) {
            if (fixAt > 1 || args.length > fixAt + 2) {
                sendError(sender, "Uso: //worldfix [mundo] fix [bloque]");
                return true;
            }
            String worldName = fixAt == 1 ? args[0] : null;
            Blk explicit = null;
            if (args.length > fixAt + 1) {
                explicit = RegionEditor.resolve(args[fixAt + 1]);
                if (explicit == null) {
                    sendError(sender, "El bloque de reemplazo no existe en PNX: " + args[fixAt + 1]);
                    return true;
                }
            }
            World level = worldFor(sender, worldName);
            if (level == null) {
                return true;
            }
            Blk fallback = RegionEditor.resolve(RegionEditor.DEFAULT_FIX_BLOCK);
            WorldScan.start(sender, level, true, explicit, fallback);
            return true;
        }

        /** Mundo indicado, o el del jugador, o el por defecto desde consola. Avisa y devuelve null si no hay ninguno. */
        private static World worldFor(Actor sender, String worldName) {
            if (worldName != null) {
                World level = Platform.host().world(worldName);
                if (level == null) {
                    sendError(sender, "No existe el mundo: " + worldName);
                }
                return level;
            }
            if (sender.player() != null) {
                return sender.player().world();
            }
            World level = Platform.host().defaultWorld();
            if (level == null) {
                sendError(sender, "No hay un mundo por defecto. Indica el mundo: //worldfix <mundo>");
            }
            return level;
        }
    }

    public static final class FixBlockCommand extends CommandBase {
        public FixBlockCommand() {
            super("/fixblock", "Repara los bloques rotos de la selección: id original, vecinos o cobblestone (-t: solo árboles)",
                    "//fixblock [-t] [bloque]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            boolean trees = false;
            int skip = 0;
            while (skip < args.length && args[skip].startsWith("-")) {
                if (args[skip].equals("-t")) {
                    trees = true;
                } else if (!args[skip].equals("-a")) {
                    sendError(sender, "Opción desconocida: " + args[skip] + " (usa -t o nada)");
                    return true;
                }
                skip++;
            }
            final boolean treeOnly = trees;
            Blk explicit = null;
            String label;
            if (args.length > skip) {
                explicit = RegionEditor.resolve(args[skip]);
                if (explicit == null) {
                    sendError(sender, "El bloque de reemplazo no existe en PNX: " + args[skip]);
                    return true;
                }
                label = "por " + args[skip];
            } else {
                label = "según sus vecinos";
            }
            final Blk fixed = explicit;
            Blk fallback = RegionEditor.resolve(RegionEditor.DEFAULT_FIX_BLOCK);
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Region target = region.get();
            String what = (treeOnly ? "bloques rotos de árboles reparados " : "bloques rotos reparados ") + label;
            if (batchIfLarge(sender, player, target,
                    () -> BatchJob.fixBroken(target, fixed, fallback, treeOnly), what)) {
                return true;
            }
            runEdit(sender, player, target, () -> RegionEditor.fixBroken(target, fixed, fallback, treeOnly), what);
            return true;
        }
    }

    // ---------- portapapeles ----------

    public static final class CopyCommand extends CommandBase {
        public CopyCommand() {
            super("/copy", "Copia la selección al portapapeles", "//copy");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            if (region.get().volume() > RegionEditor.COPY_MAX_VOLUME) {
                sendError(sender, "La selección supera el máximo de " + RegionEditor.COPY_MAX_VOLUME + " bloques.");
                return true;
            }
            Clipboard.Clip clip = Clipboard.copy(region.get(), player.blockX(), player.blockY(),
                    player.blockZ());
            Clipboard.set(player.name(), clip);
            sender.send(OK + "Copiados " + fmt(clip.volume()) + " bloques al portapapeles");
            return true;
        }
    }

    public static final class CutCommand extends CommandBase {
        public CutCommand() {
            super("/cut", "Copia la selección al portapapeles y la borra", "//cut");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Region r = region.get();
            if (r.volume() > RegionEditor.COPY_MAX_VOLUME) {
                sendError(sender, "La selección supera el máximo de " + RegionEditor.COPY_MAX_VOLUME + " bloques.");
                return true;
            }
            Clipboard.set(player.name(), Clipboard.copy(r, player.blockX(), player.blockY(),
                    player.blockZ()));
            Blk air = RegionEditor.resolve(RegionEditor.AIR);
            runEdit(sender, player, r, () -> RegionEditor.fill(r, air), "bloques cortados al portapapeles");
            return true;
        }
    }

    /**
     * Aviso sobre las posiciones que no se pudieron escribir (fuera de la altura del mundo o con error).
     * Devuelve cadena vacía si no hubo ninguna, para no mostrar nada en el caso normal.
     */
    static String failureNote(long failed) {
        if (failed <= 0) {
            return "";
        }
        return ". No se pudieron colocar " + fmt(failed) + " bloques (fuera de la altura del mundo o con error)";
    }

    public static final class PasteCommand extends CommandBase {
        /**
         * Hasta este tamaño el pegado es inmediato. Por encima, va por lotes para repartir el trabajo entre ticks
         * y no mandar de golpe miles de cambios al cliente.
         */
        static final long PASTE_SYNC_MAX = 65_536L;

        public PasteCommand() {
            super("/paste", "Pega el portapapeles en tu posición actual", "//paste");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Optional<Clipboard.Clip> clip = Clipboard.get(player.name());
            if (clip.isEmpty()) {
                sendError(sender, "El portapapeles está vacío. Usa //copy o //cut primero.");
                return true;
            }
            if (clip.get().volume() > PASTE_SYNC_MAX) {
                pasteBatch(sender, player, clip.get());
                return true;
            }
            if (BatchJobs.isRunning(player.name())) {
                sendError(sender, BUSY);
                return true;
            }
            try {
                Edit edit = Clipboard.paste(clip.get(), player.world(), player.blockX(), player.blockY(),
                        player.blockZ());
                History.push(player.name(), edit);
                sender.send(OK + fmt(edit.changed()) + " bloques pegados" + failureNote(edit.failed()));
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
            }
            return true;
        }

        /** Pega un portapapeles grande (esquemas) por lotes, para no bloquear el servidor. */
        private static void pasteBatch(Actor sender, PlayerRef player, Clipboard.Clip clip) {
            String name = player.name();
            if (clip.volume() > RegionEditor.SCHEM_MAX_VOLUME) {
                sendError(sender, "El portapapeles tiene " + fmt(clip.volume()) + " bloques; el máximo es "
                        + fmt(RegionEditor.SCHEM_MAX_VOLUME) + ".");
                return;
            }
            if (BatchJobs.isRunning(name)) {
                sendError(sender, BUSY);
                return;
            }
            BatchJobs.start(name, sender, "bloques pegados",
                    BatchJob.paste(clip, player.world(), player.blockX(), player.blockY(), player.blockZ()),
                    edit -> History.push(name, edit));
        }
    }

    /** //undo [n]: deshace la última operación, o las n últimas. */
    public static final class UndoCommand extends CommandBase {
        public UndoCommand() {
            super("/undo", "Deshace la última operación (o varias: //undo <n>)", "//undo [n]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            int times = 1;
            if (args.length > 0) {
                times = parseCount(sender, args[0], 1, History.MAX_ENTRIES);
                if (times < 0) {
                    return true;
                }
            }
            if (BatchJobs.isRunning(player.name())) {
                sendError(sender, BUSY);
                return true;
            }
            int done = 0;
            long changed = 0;
            for (int i = 0; i < times; i++) {
                Optional<Edit> edit = History.popUndo(player.name());
                if (edit.isEmpty()) {
                    break;
                }
                if (edit.get().changed() > RegionEditor.MAX_VOLUME) {
                    if (done == 0) {
                        startBatchRestore(sender, player.name(), edit.get(), true);
                        return true;
                    }
                    History.pushUndo(player.name(), edit.get());
                    break;
                }
                Edit inverse;
                try {
                    inverse = RegionEditor.restore(edit.get());
                } catch (RuntimeException e) {
                    sendInternalError(sender, e);
                    return true;
                }
                History.pushRedo(player.name(), inverse);
                changed += inverse.changed();
                done++;
            }
            if (done == 0) {
                sendError(sender, "No hay operaciones para deshacer.");
                return true;
            }
            sender.send(OK + "Deshechas " + done + " operación(es), " + fmt(changed)
                    + " bloques (usa //redo para rehacer)");
            return true;
        }
    }

    /** //redo [n]: rehace la última operación deshecha, o las n últimas. */
    public static final class RedoCommand extends CommandBase {
        public RedoCommand() {
            super("/redo", "Rehace la última operación deshecha (o varias: //redo <n>)", "//redo [n]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            int times = 1;
            if (args.length > 0) {
                times = parseCount(sender, args[0], 1, History.MAX_ENTRIES);
                if (times < 0) {
                    return true;
                }
            }
            if (BatchJobs.isRunning(player.name())) {
                sendError(sender, BUSY);
                return true;
            }
            int done = 0;
            long changed = 0;
            for (int i = 0; i < times; i++) {
                Optional<Edit> edit = History.popRedo(player.name());
                if (edit.isEmpty()) {
                    break;
                }
                if (edit.get().changed() > RegionEditor.MAX_VOLUME) {
                    if (done == 0) {
                        startBatchRestore(sender, player.name(), edit.get(), false);
                        return true;
                    }
                    History.pushRedo(player.name(), edit.get());
                    break;
                }
                Edit inverse;
                try {
                    inverse = RegionEditor.restore(edit.get());
                } catch (RuntimeException e) {
                    sendInternalError(sender, e);
                    return true;
                }
                History.pushUndo(player.name(), inverse);
                changed += inverse.changed();
                done++;
            }
            if (done == 0) {
                sendError(sender, "No hay operaciones para rehacer.");
                return true;
            }
            sender.send(OK + "Rehechas " + done + " operación(es), " + fmt(changed) + " bloques");
            return true;
        }
    }

    /** //replacenear &lt;radio&gt; [de] &lt;a&gt;: reemplaza bloques en un cubo alrededor de tu posición. */
    public static final class ReplaceNearCommand extends CommandBase {
        public ReplaceNearCommand() {
            super("/replacenear", "Reemplaza bloques en un cubo alrededor de tu posición",
                    "//replacenear <radio> [de] <a>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 2 || args.length > 3) {
                sendError(sender, "Uso: //replacenear <radio> [de] <a>");
                return true;
            }
            int radius = parseCount(sender, args[0], 1, 50);
            if (radius < 0) {
                return true;
            }
            String fromSpec = args.length == 3 ? args[1] : "*";
            String toSpec = args[args.length - 1];
            Replace.Mask mask;
            Replace.BlockPattern pattern;
            try {
                mask = Replace.parseMask(fromSpec);
                pattern = Replace.parsePattern(toSpec);
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
                return true;
            }
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            Region near = new Region(player.world(),
                    px - radius, py - radius, pz - radius, px + radius, py + radius, pz + radius);
            runEdit(sender, player, near, () -> RegionEditor.replaceWith(near, mask, pattern),
                    "bloques reemplazados cerca de ti por " + toSpec);
            return true;
        }
    }

    /** //rotate &lt;90|180|270&gt;: gira el portapapeles alrededor del eje vertical. */
    public static final class RotateCommand extends CommandBase {
        public RotateCommand() {
            super("/rotate", "Gira el portapapeles alrededor del eje vertical", "//rotate <90|180|270>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || !(args[0].equals("90") || args[0].equals("180") || args[0].equals("270"))) {
                sendError(sender, "Uso: //rotate <90|180|270>");
                return true;
            }
            Optional<Clipboard.Clip> clip = Clipboard.get(player.name());
            if (clip.isEmpty()) {
                sendError(sender, "El portapapeles está vacío. Usa //copy primero.");
                return true;
            }
            int turns = Integer.parseInt(args[0]) / 90;
            Clipboard.set(player.name(), Clipboard.rotateY(clip.get(), turns));
            sender.send(OK + "Portapapeles girado " + args[0] + "°. Usa //paste para pegarlo.");
            return true;
        }
    }

    /** //flipclip &lt;x|y|z&gt;: voltea el portapapeles a lo largo de un eje. */
    public static final class FlipClipCommand extends CommandBase {
        public FlipClipCommand() {
            super("/flipclip", "Voltea el portapapeles a lo largo de un eje", "//flipclip <x|y|z>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || args[0].length() != 1 || "xyz".indexOf(args[0].charAt(0)) < 0) {
                sendError(sender, "Uso: //flipclip <x|y|z>");
                return true;
            }
            Optional<Clipboard.Clip> clip = Clipboard.get(player.name());
            if (clip.isEmpty()) {
                sendError(sender, "El portapapeles está vacío. Usa //copy primero.");
                return true;
            }
            char axis = Character.toLowerCase(args[0].charAt(0));
            Clipboard.set(player.name(), Clipboard.flip(clip.get(), axis));
            sender.send(OK + "Portapapeles volteado en el eje " + axis + ". Usa //paste para pegarlo.");
            return true;
        }
    }

    /** //clearclipboard: borra el portapapeles. */
    public static final class ClearClipboardCommand extends CommandBase {
        public ClearClipboardCommand() {
            super("/clearclipboard", "Borra el portapapeles", "//clearclipboard");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Clipboard.clear(player.name());
            sender.send(OK + "Portapapeles borrado.");
            return true;
        }
    }

    // ---------- movimiento y patrones ----------

    /** //move <cantidad> <dirección>: mueve la selección y deja aire donde estaba. */
    public static final class MoveCommand extends CommandBase {
        public MoveCommand() {
            super("/move", "Mueve la selección en una dirección", "//move <cantidad> <n|s|e|w|u|d>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length != 2) {
                sendError(sender, "Uso: //move <cantidad> <n|s|e|w|u|d>");
                return true;
            }
            int n = parseCount(sender, args[0], 1, 256);
            if (n < 0) {
                return true;
            }
            Direction dir = Direction.parse(args[1]);
            if (dir == null) {
                sendError(sender, "Dirección desconocida: " + args[1] + " (usa n, s, e, w, u o d).");
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Blk air = RegionEditor.resolve(RegionEditor.AIR);
            runEdit(sender, player, region.get(),
                    () -> RegionEditor.move(region.get(), dir.dx * n, dir.dy * n, dir.dz * n, air),
                    "bloques movidos " + n + " hacia " + dir.label);
            return true;
        }
    }

    /** //stack <cantidad> <dirección>: repite la selección en lotes sin congelar el servidor. */
    public static final class StackCommand extends CommandBase {
        public StackCommand() {
            super("/stack", "Repite la selección en una dirección (límite 100T de bloques)",
                    "//stack <cantidad> <n|s|e|w|u|d>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length != 2) {
                sendError(sender, "Uso: //stack <cantidad> <n|s|e|w|u|d>");
                return true;
            }
            int n = parseCount(sender, args[0], 1, RegionEditor.STACK_MAX_COUNT);
            if (n < 0) {
                return true;
            }
            Direction dir = Direction.parse(args[1]);
            if (dir == null) {
                sendError(sender, "Dirección desconocida: " + args[1] + " (usa n, s, e, w, u o d).");
                return true;
            }
            Optional<Region> optional = requireRegion(sender, player);
            if (optional.isEmpty()) {
                return true;
            }
            Region region = optional.get();
            if (region.volume() > RegionEditor.STACK_BASE_MAX_VOLUME) {
                sendError(sender, "La selección base de //stack tiene un máximo de "
                        + fmt(RegionEditor.STACK_BASE_MAX_VOLUME) + " bloques para copiarla.");
                return true;
            }
            long total = region.volume() * (long) n;
            if (total > RegionEditor.STACK_MAX_VOLUME) {
                sendError(sender, "El apilado produciría " + fmt(total) + " posiciones; el máximo configurado es "
                        + fmt(RegionEditor.STACK_MAX_VOLUME) + " (100T). Reduce la cantidad o la selección.");
                return true;
            }

            // Comprobar todo el destino antes de empezar, así las copias verticales no
            // intentan escribir por encima del techo o por debajo del suelo del mundo.
            long sizeX = (long) region.maxX() - region.minX() + 1L;
            long sizeY = (long) region.maxY() - region.minY() + 1L;
            long sizeZ = (long) region.maxZ() - region.minZ() + 1L;
            long shiftX = dir.dx * sizeX * n;
            long shiftY = dir.dy * sizeY * n;
            long shiftZ = dir.dz * sizeZ * n;
            long endMinX = region.minX() + shiftX;
            long endMaxX = region.maxX() + shiftX;
            long endMinY = region.minY() + shiftY;
            long endMaxY = region.maxY() + shiftY;
            long endMinZ = region.minZ() + shiftZ;
            long endMaxZ = region.maxZ() + shiftZ;
            long lowestY = Math.min(region.minY(), endMinY);
            long highestY = Math.max(region.maxY(), endMaxY);
            if (Math.min(region.minX(), endMinX) < Integer.MIN_VALUE
                    || Math.max(region.maxX(), endMaxX) > Integer.MAX_VALUE
                    || Math.min(region.minZ(), endMinZ) < Integer.MIN_VALUE
                    || Math.max(region.maxZ(), endMaxZ) > Integer.MAX_VALUE) {
                sendError(sender, "El apilado excede los límites de coordenadas del mundo.");
                return true;
            }
            if (lowestY < Integer.MIN_VALUE || highestY > Integer.MAX_VALUE
                    || !region.level().inYRange((int) lowestY)
                    || !region.level().inYRange((int) highestY)) {
                sendError(sender, "El apilado saldría de la altura del mundo. El destino debe quedar dentro de "
                        + "los límites verticales.");
                return true;
            }
            if (BatchJobs.isRunning(player.name())) {
                sendError(sender, BUSY);
                return true;
            }
            try {
                BatchJob job = BatchJob.stack(region, dir.dx, dir.dy, dir.dz, n);
                String summary = "bloques apilados " + n + " veces hacia " + dir.label;
                BatchJobs.start(player.name(), sender, summary, job,
                        edit -> History.push(player.name(), edit));
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
            } catch (RuntimeException e) {
                sendInternalError(sender, e);
            }
            return true;
        }
    }

    /** //overlay <bloque>: pone el bloque encima de la superficie de cada columna. */
    public static final class OverlayCommand extends CommandBase {
        public OverlayCommand() {
            super("/overlay", "Pone un bloque encima de la superficie de la selección", "//overlay <bloque>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, "Uso: //overlay <bloque>");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            runEdit(sender, player, region.get(), () -> RegionEditor.overlay(region.get(), template),
                    "bloques puestos sobre la superficie con " + args[0]);
            return true;
        }
    }

    /** @return el número entre min y max, o -1 si no es válido (y envía el error). */
    private static int parseCount(Actor sender, String text, int min, int max) {
        int value;
        try {
            value = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            sendError(sender, "La cantidad debe ser un número entero.");
            return -1;
        }
        if (value < min || value > max) {
            sendError(sender, "La cantidad debe estar entre " + min + " y " + max + ".");
            return -1;
        }
        return value;
    }

    // ---------- hacha ----------

    /** //wand: da la hacha de selección (click izquierdo = pos1, derecho = pos2). */
    public static final class WandCommand extends CommandBase {
        public WandCommand() {
            super("/wand", "Te da la hacha de selección", "//wand");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (!Wand.give(player)) {
                sendError(sender, "Tu inventario está lleno; libera un espacio y vuelve a usar //wand.");
                return true;
            }
            sender.send(OK + "Recibiste la hacha. Click izquierdo = pos1, click derecho = pos2.");
            return true;
        }
    }

    // ---------- brochas ----------

    /** //brush: configura la brocha y da la herramienta (clic derecho aplica la forma). */
    public static final class BrushCommand extends CommandBase {
        private static final String USAGE = "//brush <bloque> [radio] [esfera|cilindro|cubo]";

        public BrushCommand() {
            super("/brush", "Configura la brocha y te da la herramienta", USAGE);
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length == 0) {
                if (Brush.getSettings(player.name()).isEmpty()) {
                    sendError(sender, "Uso: " + USAGE);
                    return true;
                }
                giveTool(sender, player);
                return true;
            }
            String id = RegionEditor.canonicalId(args[0]);
            if (id == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            int radius = Brush.DEFAULT_RADIUS;
            if (args.length > 1) {
                try {
                    radius = Integer.parseInt(args[1]);
                } catch (NumberFormatException e) {
                    sendError(sender, "El radio debe ser un número entero.");
                    return true;
                }
                if (radius < 1 || radius > Brush.MAX_RADIUS) {
                    sendError(sender, "El radio debe estar entre 1 y " + Brush.MAX_RADIUS + ".");
                    return true;
                }
            }
            Brush.Shape shape = Brush.Shape.SPHERE;
            if (args.length > 2) {
                shape = Brush.Shape.parse(args[2]);
                if (shape == null) {
                    sendError(sender, "Forma desconocida: " + args[2] + " (usa esfera, cilindro o cubo).");
                    return true;
                }
            }
            Brush.setSettings(player.name(), new Brush.Settings(id, shape, radius));
            sender.send(OK + "Brocha: " + id + ", radio " + radius + ", forma " + shape.name().toLowerCase(Locale.ROOT));
            giveTool(sender, player);
            return true;
        }

        private static void giveTool(Actor sender, PlayerRef player) {
            if (!Brush.give(player)) {
                sendError(sender, "Tu inventario está lleno; libera un espacio y vuelve a usar //brush.");
                return;
            }
            sender.send(OK + "Recibiste la brocha. Clic derecho sobre un bloque para aplicarla.");
        }
    }

    // ---------- análisis y limpieza ----------

    /** //distr: cuenta los bloques de la selección por tipo. */
    public static final class DistrCommand extends CommandBase {
        public DistrCommand() {
            super("/distr", "Cuenta los tipos de bloque de la selección", "//distr");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            try {
                java.util.Map<String, Long> counts = RegionEditor.distribution(region.get());
                long total = region.get().volume();
                sender.send(OK + "Distribución de " + fmt(total) + " bloques (" + counts.size() + " tipos):");
                int shown = 0;
                for (java.util.Map.Entry<String, Long> e : counts.entrySet()) {
                    if (shown++ == 10) {
                        sender.send("  ... y " + (counts.size() - 10) + " tipos más");
                        break;
                    }
                    double pct = 100.0 * e.getValue() / total;
                    sender.send(String.format(Locale.ROOT, "  %s: %s (%.1f%%)", e.getKey(), fmt(e.getValue()), pct));
                }
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
            }
            return true;
        }
    }

    /** //removeabove <capas>: borra capas de bloques justo encima de la selección. */
    public static final class RemoveAboveCommand extends CommandBase {
        public RemoveAboveCommand() {
            super("/removeabove", "Borra capas de bloques encima de la selección", "//removeabove <capas>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            return removeLayers(sender, args, true);
        }
    }

    /** //removebelow <capas>: borra capas de bloques justo debajo de la selección. */
    public static final class RemoveBelowCommand extends CommandBase {
        public RemoveBelowCommand() {
            super("/removebelow", "Borra capas de bloques debajo de la selección", "//removebelow <capas>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            return removeLayers(sender, args, false);
        }
    }

    private static boolean removeLayers(Actor sender, String[] args, boolean above) {
        PlayerRef player = requirePlayer(sender);
        if (player == null) {
            return true;
        }
        String name = above ? "removeabove" : "removebelow";
        if (args.length != 1) {
            sendError(sender, "Uso: //" + name + " <capas>");
            return true;
        }
        int layers = parseCount(sender, args[0], 1, 64);
        if (layers < 0) {
            return true;
        }
        Optional<Region> region = requireRegion(sender, player);
        if (region.isEmpty()) {
            return true;
        }
        Blk air = RegionEditor.resolve(RegionEditor.AIR);
        if (above) {
            runEdit(sender, player, region.get(), () -> RegionEditor.removeAbove(region.get(), layers, air),
                    "bloques borrados en " + layers + " capas encima");
        } else {
            runEdit(sender, player, region.get(), () -> RegionEditor.removeBelow(region.get(), layers, air),
                    "bloques borrados en " + layers + " capas debajo");
        }
        return true;
    }

    /** //drain [radio]: quita agua y lava en un cubo centrado en tu posición. */
    public static final class DrainCommand extends CommandBase {
        public DrainCommand() {
            super("/drain", "Quita agua y lava alrededor de tu posición", "//drain [radio]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            int radius = Brush.DEFAULT_RADIUS;
            if (args.length > 0) {
                radius = parseCount(sender, args[0], 1, Brush.MAX_RADIUS);
                if (radius < 0) {
                    return true;
                }
            }
            java.util.Set<String> fluids = new java.util.HashSet<>();
            for (String fluid : new String[]{"minecraft:water", "minecraft:flowing_water",
                    "minecraft:lava", "minecraft:flowing_lava"}) {
                String canonical = RegionEditor.canonicalId(fluid);
                if (canonical != null) {
                    fluids.add(canonical);
                }
            }
            if (fluids.isEmpty()) {
                sendError(sender, "PNX no tiene ids de agua o lava registrados.");
                return true;
            }
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            Region cube = new Region(player.world(), px - radius, py - radius, pz - radius,
                    px + radius, py + radius, pz + radius);
            Replace.Mask mask = Replace.maskOf(fluids);
            Replace.BlockPattern air = Replace.parsePattern(RegionEditor.AIR);
            runEdit(sender, player, cube, () -> RegionEditor.replaceWith(cube, mask, air),
                    "bloques de agua o lava quitados");
            return true;
        }
    }

    // ---------- terreno ----------

    /** //naturalize: superficie de césped, 3 capas de tierra y piedra debajo, en cada columna. */
    public static final class NaturalizeCommand extends CommandBase {
        public NaturalizeCommand() {
            super("/naturalize", "Da forma natural de terreno a la selección (césped, tierra y piedra)", "//naturalize");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Blk grass = RegionEditor.resolve("minecraft:grass_block");
            Blk dirt = RegionEditor.resolve("minecraft:dirt");
            Blk stone = RegionEditor.resolve("minecraft:stone");
            if (grass == null || dirt == null || stone == null) {
                sendError(sender, "PNX no tiene registrados césped, tierra o piedra.");
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            runEdit(sender, player, region.get(), () -> RegionEditor.naturalize(region.get(), grass, dirt, stone),
                    "bloques naturalizados");
            return true;
        }
    }

    /** //green: convierte en césped la tierra que tiene aire encima. */
    public static final class GreenCommand extends CommandBase {
        public GreenCommand() {
            super("/green", "Convierte en césped la tierra expuesta al cielo en la selección", "//green");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Blk grass = RegionEditor.resolve("minecraft:grass_block");
            Blk dirt = RegionEditor.resolve("minecraft:dirt");
            if (grass == null || dirt == null) {
                sendError(sender, "PNX no tiene registrados césped o tierra.");
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            runEdit(sender, player, region.get(), () -> RegionEditor.green(region.get(), grass, dirt),
                    "bloques de tierra convertidos en césped");
            return true;
        }
    }

    /** //fill <bloque> [radio] [profundidad]: rellena huecos de aire bajo tu posición. */
    public static final class FillCommand extends CommandBase {
        public FillCommand() {
            super("/fill", "Rellena huecos de aire bajo tu posición", "//fill <bloque> [radio] [profundidad]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, "Uso: //fill <bloque> [radio] [profundidad]");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            int radius = 5;
            int depth = 1;
            if (args.length > 1) {
                radius = parseCount(sender, args[1], 1, Brush.MAX_RADIUS);
                if (radius < 0) {
                    return true;
                }
            }
            if (args.length > 2) {
                depth = parseCount(sender, args[2], 1, 16);
                if (depth < 0) {
                    return true;
                }
            }
            int r = radius;
            int d = depth;
            try {
                Edit edit = RegionEditor.fillHoles(player.world(), player.blockX(), player.blockY(),
                        player.blockZ(), r, d, template);
                History.push(player.name(), edit);
                sender.send(OK + fmt(edit.changed()) + " huecos rellenados con " + args[0]
                        + " (radio " + r + ", profundidad " + d + ")");
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
            }
            return true;
        }
    }

    // ---------- formas y transformaciones ----------

    /** //sphere usa la brocha esférica; //cyl crea un cilindro desde tu posición hacia arriba. */
    public static final class ShapeCommand extends CommandBase {
        private final Brush.Shape shape;
        private final String usage;

        public ShapeCommand(String name, Brush.Shape shape) {
            super("/" + name, shape == Brush.Shape.SPHERE
                    ? "Crea una esfera centrada en tu posición"
                    : "Crea un cilindro desde tu posición hacia arriba",
                    "//" + name + " <bloque> [radio]" + (shape == Brush.Shape.CYLINDER ? " [altura]" : ""));
            this.shape = shape;
            this.usage = "//" + name + " <bloque> [radio]"
                    + (shape == Brush.Shape.CYLINDER ? " [altura]" : "");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            int maxArgs = shape == Brush.Shape.CYLINDER ? 3 : 2;
            if (args.length < 1 || args.length > maxArgs) {
                sendError(sender, "Uso: " + usage);
                return true;
            }
            String id = RegionEditor.canonicalId(args[0]);
            if (id == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }

            int radius = Brush.DEFAULT_RADIUS;
            if (args.length >= 2) {
                int maxRadius = shape == Brush.Shape.CYLINDER
                        ? RegionEditor.CYLINDER_MAX_RADIUS : Brush.MAX_RADIUS;
                radius = parseCount(sender, args[1], 1, maxRadius);
                if (radius < 0) {
                    return true;
                }
            }

            Blk template = RegionEditor.resolve(id);
            if (shape == Brush.Shape.CYLINDER) {
                int height = Math.min(radius * 2 + 1, RegionEditor.maxCylinderHeight(radius));
                if (args.length == 3) {
                    height = parseCount(sender, args[2], 1, RegionEditor.CYLINDER_MAX_HEIGHT);
                    if (height < 0) {
                        return true;
                    }
                }
                final int r = radius;
                final int h = height;
                applyEdit(sender, player,
                        () -> RegionEditor.cylinderUp(player.world(), player.blockX(), player.blockY(),
                                player.blockZ(), r, h, template),
                        "bloques puestos con " + args[0] + " hacia arriba");
            } else {
                Brush.Settings settings = new Brush.Settings(id, shape, radius);
                applyEdit(sender, player, () -> Brush.apply(player.world(), player.blockX(),
                        player.blockY(), player.blockZ(), settings, template),
                        "bloques puestos con " + args[0]);
            }
            return true;
        }
    }

    /** //hollow: vacía el interior de la selección. */
    public static final class HollowCommand extends CommandBase {
        public HollowCommand() {
            super("/hollow", "Vacía el interior de la selección, dejando solo la capa exterior", "//hollow");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Blk air = RegionEditor.resolve(RegionEditor.AIR);
            runEdit(sender, player, region.get(), () -> RegionEditor.hollow(region.get(), air),
                    "bloques vaciados en el interior");
            return true;
        }
    }

    /** //flip x|y|z: refleja la selección en un eje. */
    public static final class FlipCommand extends CommandBase {
        public FlipCommand() {
            super("/flip", "Refleja la selección en un eje", "//flip <x|y|z>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || args[0].length() != 1 || "xyz".indexOf(args[0].charAt(0)) < 0) {
                sendError(sender, "Uso: //flip <x|y|z>");
                return true;
            }
            char axis = Character.toLowerCase(args[0].charAt(0));
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            runEdit(sender, player, region.get(), () -> RegionEditor.flip(region.get(), axis),
                    "bloques reflejados en el eje " + axis);
            return true;
        }
    }

    /**
     * //up [-f] [-n] distancia: sube al jugador. Por defecto pone cristal bajo el destino para no caer al
     * llegar; -n no lo pone; -f activa el vuelo. -g se acepta por compatibilidad (ya es el valor por defecto).
     */
    public static final class UpCommand extends CommandBase {
        /** Altura máxima del mundo Overworld en PNX (y = 319). */
        private static final int MAX_Y = 319;

        public UpCommand() {
            super("/up", "Sube al jugador una distancia (cristal bajo los pies; -n sin cristal, -f vuelo)",
                    "//up [-f] [-n] <distancia>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            boolean fly = false;
            boolean glass = true;
            String distanceText = null;
            for (String arg : args) {
                if (arg.startsWith("-")) {
                    for (char flag : arg.substring(1).toCharArray()) {
                        if (flag == 'f') {
                            fly = true;
                        } else if (flag == 'g') {
                            glass = true;
                        } else if (flag == 'n') {
                            glass = false;
                        } else {
                            sendError(sender, "Bandera desconocida: -" + flag + " (usa -f, -n o -g).");
                            return true;
                        }
                    }
                } else {
                    distanceText = arg;
                }
            }
            if (distanceText == null) {
                sendError(sender, "Uso: //up [-f] [-n] <distancia>");
                return true;
            }
            int distance = parseCount(sender, distanceText, 1, MAX_Y);
            if (distance < 0) {
                return true;
            }
            int x = player.blockX();
            int y = player.blockY();
            int z = player.blockZ();
            int targetY = y + distance;
            if (targetY > MAX_Y) {
                sendError(sender, "Ese destino está fuera del mundo (altura máxima " + MAX_Y + ").");
                return true;
            }
            if (glass) {
                try {
                    Blk template = RegionEditor.resolve("minecraft:glass");
                    if (template == null) {
                        sendError(sender, "No se encontró el bloque minecraft:glass.");
                        return true;
                    }
                    Edit platform = RegionEditor.platformAt(player.world(), x, targetY - 1, z, template);
                    History.push(player.name(), platform);
                } catch (RuntimeException e) {
                    sendError(sender, "No se pudo colocar el cristal: " + e.getMessage());
                    return true;
                }
            }
            player.teleport(player.world(), x, targetY, z);
            if (fly) {
                player.setFlight(true, true);
            }
            sender.send(OK + "Subiste " + distance + " bloques"
                    + (glass ? " (con cristal bajo los pies)" : "")
                    + (fly ? " y activaste el vuelo" : "") + ".");
            return true;
        }
    }

    /**
     * /mv create &lt;nombre&gt; void [bloque]: crea un mundo vacío (generador void) y deja un bloque en el centro.
     * /mv create &lt;nombre&gt; trapping chunk [bloque]: igual, pero llena el chunk (0, 0) entero.
     */
    public static final class MvCommand extends CommandBase {
        public MvCommand() {
            super("/mv", "Crea un mundo vacío con un bloque en el centro, o un chunk lleno; carga un mundo (Bedrock o Java); o te lleva a un mundo",
                    "/mv create <nombre> void [bloque] | /mv create <nombre> trapping chunk [bloque] | /mv load <mundo> | /mv tp <mundo>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            if (args.length > 0 && "tp".equalsIgnoreCase(args[0])) {
                teleportToWorld(sender, args);
                return true;
            }
            if (args.length > 0 && "load".equalsIgnoreCase(args[0])) {
                if (args.length != 2 || !Worlds.validName(args[1])) {
                    sendError(sender, "Uso: /mv load <mundo>");
                    return true;
                }
                WorldLoad.start(sender, args[1]);
                return true;
            }
            Worlds.Request request = Worlds.parse(args);
            if (request.error() != null) {
                sendError(sender, request.error());
                return true;
            }
            String error = Worlds.create(request.name(), request.block(), request.fullChunk());
            if (error != null) {
                sendError(sender, error);
                return true;
            }
            if (request.fullChunk()) {
                sender.send(OK + "Mundo " + request.name() + " creado. Chunk (0, 0) lleno de "
                        + request.block() + " (x 0..15, y " + Worlds.MIN_Y + ".." + Worlds.FULL_CHUNK_TOP_Y
                        + ", z 0..15).");
                return true;
            }
            sender.send(OK + "Mundo " + request.name() + " creado (vacío). Bloque " + request.block()
                    + " en x=0, y=" + Worlds.CENTER_Y + ", z=0.");
            return true;
        }

        /**
         * /mv tp &lt;mundo&gt;: te lleva al spawn del mundo. Si el mundo no está cargado pero existe en worlds/,
         * lo carga primero.
         */
        private static void teleportToWorld(Actor sender, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return;
            }
            if (args.length != 2 || !Worlds.validName(args[1])) {
                sendError(sender, "Uso: /mv tp <mundo>");
                return;
            }
            String name = args[1];
            Host host = Platform.host();
            World level = host.world(name);
            if (level == null && new File(host.dataFolder(), "worlds/" + name).isDirectory()) {
                host.loadWorld(name);
                level = host.world(name);
            }
            if (level == null) {
                sendError(sender, "No existe el mundo " + name + " (ni cargado ni en worlds/).");
                return;
            }
            int[] spawn = level.safeSpawn();
            if (!player.teleport(level, spawn[0], spawn[1], spawn[2])) {
                sendError(sender, "No se pudo teletransportar al mundo " + name + ".");
                return;
            }
            sender.send(OK + "Teletransportado al mundo " + name + ".");
        }
    }

    /**
     * //symmetry &lt;1|2|3|off&gt;: arma un clic para fijar el centro del espejo (estilo Axion).
     * 1 = norte y sur, 2 = este y oeste, 3 = los cuatro lados. Sin argumentos muestra el estado.
     */
    public static final class SymmetryCommand extends CommandBase {
        public SymmetryCommand() {
            super("/symmetry", "Simetría: 1 norte-sur, 2 este-oeste, 3 los cuatro lados; clic derecho fija el centro",
                    "//symmetry <1|2|3|off>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            String name = player.name();
            if (args.length == 0) {
                Optional<Symmetry.Anchor> anchor = Symmetry.anchor(name);
                Optional<List<Symmetry.Axis>> pending = Symmetry.pending(name);
                if (anchor.isPresent()) {
                    Symmetry.Anchor a = anchor.get();
                    sender.send(OK + "Simetría activa en " + a.x() + ", " + a.y() + ", " + a.z()
                            + " (modo " + Symmetry.modeLabel(a.axes()) + ").");
                } else if (pending.isPresent()) {
                    sender.send(OK + "Haz clic derecho sobre el centro (modo "
                            + Symmetry.modeLabel(pending.get()) + ").");
                } else {
                    sender.send(OK + "Simetría apagada. Uso: //symmetry <1|2|3|off>");
                }
                return true;
            }
            String arg = args[0].toLowerCase(Locale.ROOT);
            if (arg.equals("off") || arg.equals("apagar")) {
                Symmetry.clear(name);
                sender.send(OK + "Simetría apagada.");
                return true;
            }
            Optional<List<Symmetry.Axis>> axes = Symmetry.parseMode(arg);
            if (axes.isEmpty()) {
                sendError(sender, "Modo no válido. Usa 1 (norte y sur), 2 (este y oeste), 3 (los cuatro) u off.");
                return true;
            }
            Symmetry.arm(name, axes.get());
            sender.send(OK + "Haz clic derecho sobre el bloque que será el centro (modo "
                    + Symmetry.modeLabel(axes.get()) + ").");
            return true;
        }
    }

    /** //expand y //contract &lt;cantidad&gt; &lt;dirección&gt;: cambian el tamaño de la selección por un lado. */
    public static final class ExpandCommand extends CommandBase {
        private final boolean shrink;

        public ExpandCommand(boolean shrink) {
            super(shrink ? "/contract" : "/expand",
                    shrink ? "Reduce la selección desde un lado" : "Agranda la selección hacia un lado",
                    shrink ? "//contract <cantidad> <n|s|e|w|u|d>" : "//expand <cantidad> <n|s|e|w|u|d>");
            this.shrink = shrink;
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            String usage = shrink ? "Uso: //contract <cantidad> <n|s|e|w|u|d>" : "Uso: //expand <cantidad> <n|s|e|w|u|d>";
            if (args.length < 2) {
                sendError(sender, usage);
                return true;
            }
            int n = parseCount(sender, args[0], 1, 256);
            if (n < 0) {
                return true;
            }
            Direction d = Direction.parse(args[1]);
            if (d == null) {
                sendError(sender, "Dirección no válida. " + usage);
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            try {
                Region out = shrink
                        ? Selections.contract(region.get(), d, n)
                        : Selections.expand(region.get(), d, n);
                Selections.setRegion(player.name(), out);
                sender.send(OK + (shrink ? "Selección reducida " : "Selección agrandada ") + n
                        + " bloques hacia " + d.label + ". Ahora tiene " + fmt(out.volume()) + " bloques.");
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
            }
            return true;
        }
    }

    /** //shift &lt;cantidad&gt; &lt;dirección&gt;: mueve la selección sin mover bloques. */
    public static final class ShiftCommand extends CommandBase {
        public ShiftCommand() {
            super("/shift", "Mueve la selección sin mover bloques", "//shift <cantidad> <n|s|e|w|u|d>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 2) {
                sendError(sender, "Uso: //shift <cantidad> <n|s|e|w|u|d>");
                return true;
            }
            int n = parseCount(sender, args[0], 1, 256);
            if (n < 0) {
                return true;
            }
            Direction d = Direction.parse(args[1]);
            if (d == null) {
                sendError(sender, "Dirección no válida. Uso: //shift <cantidad> <n|s|e|w|u|d>");
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Selections.setRegion(player.name(), Selections.shift(region.get(), d, n));
            sender.send(OK + "Selección movida " + n + " bloques hacia " + d.label + ".");
            return true;
        }
    }

    /** //desel: quita la selección actual. */
    public static final class DeselCommand extends CommandBase {
        public DeselCommand() {
            super("/desel", "Quita la selección actual", "//desel");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Selections.clear(player.name());
            sender.send(OK + "Selección eliminada.");
            return true;
        }
    }

    /** //center &lt;bloque&gt;: coloca un bloque en el centro exacto de la selección. */
    public static final class CenterCommand extends CommandBase {
        public CenterCommand() {
            super("/center", "Coloca un bloque en el centro de la selección", "//center <bloque>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, "Uso: //center <bloque>");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Region r = region.get();
            int cx = (r.minX() + r.maxX()) / 2;
            int cy = (r.minY() + r.maxY()) / 2;
            int cz = (r.minZ() + r.maxZ()) / 2;
            runEdit(sender, player, r, () -> RegionEditor.platformAt(r.level(), cx, cy, cz, template),
                    "bloque colocado en el centro");
            return true;
        }
    }

    /** //faces &lt;bloque&gt;: caras completas de la selección (laterales, techo y suelo). */
    public static final class FacesCommand extends CommandBase {
        public FacesCommand() {
            super("/faces", "Construye las caras de la selección (laterales, techo y suelo)", "//faces <bloque>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, "Uso: //faces <bloque>");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Region target = region.get();
            if (batchIfLarge(sender, player, target, () -> BatchJob.faces(target, template),
                    "bloques en las caras")) {
                return true;
            }
            runEdit(sender, player, target, () -> RegionEditor.faces(target, template),
                    "bloques en las caras");
            return true;
        }
    }

    /** //line &lt;bloque&gt;: dibuja una línea entre pos1 y pos2. */
    public static final class LineCommand extends CommandBase {
        public LineCommand() {
            super("/line", "Dibuja una línea de bloques entre pos1 y pos2", "//line <bloque>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, "Uso: //line <bloque>");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Point> a = Selections.getPos1(player.name());
            Optional<Point> b = Selections.getPos2(player.name());
            if (a.isEmpty() || b.isEmpty() || !a.get().level().sameWorld(b.get().level())) {
                sendError(sender, "Marca pos1 y pos2 en el mismo mundo primero.");
                return true;
            }
            Point p1 = a.get();
            Point p2 = b.get();
            applyEdit(sender, player, () -> RegionEditor.line(p1.level(),
                    p1.x(), p1.y(), p1.z(), p2.x(), p2.y(), p2.z(), template), "bloques en la línea");
            return true;
        }
    }

    /** //extinguish [radio]: quita fuego y fuego de alma en un cubo alrededor de tu posición. */
    public static final class ExtinguishCommand extends CommandBase {
        public ExtinguishCommand() {
            super("/extinguish", "Apaga el fuego en un cubo alrededor de tu posición", "//extinguish [radio]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            int radius = 20;
            if (args.length > 0) {
                radius = parseCount(sender, args[0], 1, 50);
                if (radius < 0) {
                    return true;
                }
            }
            Replace.Mask mask;
            Replace.BlockPattern pattern;
            try {
                mask = Replace.parseMask("minecraft:fire,minecraft:soul_fire");
                pattern = Replace.parsePattern("minecraft:air");
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
                return true;
            }
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            Region near = new Region(player.world(),
                    px - radius, py - radius, pz - radius, px + radius, py + radius, pz + radius);
            runEdit(sender, player, near, () -> RegionEditor.replaceWith(near, mask, pattern),
                    "bloques de fuego apagados");
            return true;
        }
    }

    /** //snow [radio]: pone capas de nieve sobre la superficie alrededor de tu posición. */
    public static final class SnowCommand extends CommandBase {
        public SnowCommand() {
            super("/snow", "Pone capas de nieve sobre la superficie alrededor de tu posición", "//snow [radio]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            int radius = 10;
            if (args.length > 0) {
                radius = parseCount(sender, args[0], 1, 30);
                if (radius < 0) {
                    return true;
                }
            }
            Blk snowLayer = RegionEditor.resolve("minecraft:snow_layer");
            if (snowLayer == null) {
                sendError(sender, "No se encontró el bloque minecraft:snow_layer en PNX.");
                return true;
            }
            World level = player.world();
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            int snowRadius = radius;
            applyEdit(sender, player, () -> RegionEditor.snow(level, px, py, pz, snowRadius, snowLayer),
                    "capas de nieve puestas");
            return true;
        }
    }

    /** //smooth [iteraciones]: suaviza la superficie de la selección. */
    public static final class SmoothCommand extends CommandBase {
        public SmoothCommand() {
            super("/smooth", "Suaviza la superficie de la selección", "//smooth [iteraciones]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            int iterations = 1;
            if (args.length > 0) {
                iterations = parseCount(sender, args[0], 1, 10);
                if (iterations < 0) {
                    return true;
                }
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Blk fill = RegionEditor.resolve(RegionEditor.DEFAULT_FIX_BLOCK);
            Blk air = RegionEditor.resolve(RegionEditor.AIR);
            if (fill == null || air == null) {
                sendError(sender, "No se encontraron los bloques base de PNX para suavizar.");
                return true;
            }
            Region r = region.get();
            int passes = iterations;
            runEdit(sender, player, r, () -> RegionEditor.smooth(r, passes, fill, air),
                    "columnas suavizadas (" + passes + " pasadas)");
            return true;
        }
    }

    /** //pyramid &lt;bloque&gt; [tamaño]: pirámide sólida con la base en tu altura, centrada en ti. */
    public static final class PyramidCommand extends CommandBase {
        public PyramidCommand() {
            super("/pyramid", "Construye una pirámide centrada en tu posición", "//pyramid <bloque> [tamaño]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || args.length > 2) {
                sendError(sender, "Uso: //pyramid <bloque> [tamaño]");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            int size = 5;
            if (args.length == 2) {
                size = parseCount(sender, args[1], 1, 30);
                if (size < 0) {
                    return true;
                }
            }
            World level = player.world();
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            int pyramidSize = size;
            applyEdit(sender, player, () -> RegionEditor.pyramid(level, px, py, pz, pyramidSize, template),
                    "bloques de pirámide");
            return true;
        }
    }

    /** //thaw [radio]: derrite hielo a agua y quita la nieve en un cubo alrededor de tu posición. */
    public static final class ThawCommand extends CommandBase {
        public ThawCommand() {
            super("/thaw", "Derrite el hielo y quita la nieve alrededor de tu posición", "//thaw [radio]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            int radius = 10;
            if (args.length > 0) {
                radius = parseCount(sender, args[0], 1, 50);
                if (radius < 0) {
                    return true;
                }
            }
            Replace.Mask ice;
            Replace.Mask snow;
            Replace.BlockPattern water;
            Replace.BlockPattern air;
            try {
                ice = Replace.parseMask("minecraft:ice");
                snow = Replace.parseMask("minecraft:snow_layer");
                water = Replace.parsePattern("minecraft:water");
                air = Replace.parsePattern("minecraft:air");
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
                return true;
            }
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            Region near = new Region(player.world(),
                    px - radius, py - radius, pz - radius, px + radius, py + radius, pz + radius);
            runEdit(sender, player, near, () -> {
                RegionEditor.Edit melted = RegionEditor.replaceWith(near, ice, water);
                RegionEditor.Edit unsnowed = RegionEditor.replaceWith(near, snow, air);
                return Symmetry.merge(near.level(), List.of(melted, unsnowed));
            }, "bloques descongelados");
            return true;
        }
    }

    /** //clearhistory: borra el historial de //undo y //redo del jugador. */
    public static final class ClearHistoryCommand extends CommandBase {
        public ClearHistoryCommand() {
            super("/clearhistory", "Borra el historial de //undo y //redo", "//clearhistory");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            History.clear(player.name());
            sender.send(OK + "Historial borrado.");
            return true;
        }
    }

    /** //hsphere y //hcyl &lt;bloque&gt; [radio]: esfera o cilindro huecos centrados en tu posición. */
    public static final class HollowShapeCommand extends CommandBase {
        private final Brush.Shape shape;
        private final String name;

        public HollowShapeCommand(String name, Brush.Shape shape) {
            super("/" + name, shape == Brush.Shape.SPHERE
                    ? "Esfera hueca centrada en tu posición" : "Cilindro hueco centrado en tu posición",
                    "//" + name + " <bloque> [radio]");
            this.name = name;
            this.shape = shape;
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || args.length > 2) {
                sendError(sender, "Uso: //" + name + " <bloque> [radio]");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            int radius = Brush.DEFAULT_RADIUS;
            if (args.length == 2) {
                radius = parseCount(sender, args[1], 1, Brush.MAX_RADIUS);
                if (radius < 0) {
                    return true;
                }
            }
            World level = player.world();
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            int r = radius;
            applyEdit(sender, player, () -> RegionEditor.hollowShape(level, px, py, pz, shape, r, template),
                    "bloques de la forma hueca");
            return true;
        }
    }

    /** //cone &lt;bloque&gt; [radio] [altura]: cono sólido con la base a tus pies. */
    public static final class ConeCommand extends CommandBase {
        public ConeCommand() {
            super("/cone", "Construye un cono con la base a tus pies", "//cone <bloque> [radio] [altura]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || args.length > 3) {
                sendError(sender, "Uso: //cone <bloque> [radio] [altura]");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            int radius = 5;
            int height = 10;
            if (args.length >= 2) {
                radius = parseCount(sender, args[1], 1, 30);
                if (radius < 0) {
                    return true;
                }
            }
            if (args.length == 3) {
                height = parseCount(sender, args[2], 1, 60);
                if (height < 0) {
                    return true;
                }
            }
            World level = player.world();
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            int r = radius;
            int h = height;
            applyEdit(sender, player, () -> RegionEditor.cone(level, px, py, pz, r, h, template),
                    "bloques de cono");
            return true;
        }
    }

    /** //outline &lt;bloque&gt;: contorno de aristas de la selección (sin caras). */
    public static final class OutlineCommand extends CommandBase {
        public OutlineCommand() {
            super("/outline", "Pone bloques en las aristas de la selección", "//outline <bloque>");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, "Uso: //outline <bloque>");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            runEdit(sender, player, region.get(), () -> RegionEditor.outline(region.get(), template),
                    "bloques en las aristas");
            return true;
        }
    }

    /** //torus &lt;bloque&gt; [radio mayor] [radio menor]: dona horizontal centrada en tu posición. */
    public static final class TorusCommand extends CommandBase {
        public TorusCommand() {
            super("/torus", "Construye un toro (dona) horizontal centrado en tu posición",
                    "//torus <bloque> [radio mayor] [radio menor]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || args.length > 3) {
                sendError(sender, "Uso: //torus <bloque> [radio mayor] [radio menor]");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            int major = 5;
            int minor = 2;
            if (args.length >= 2) {
                major = parseCount(sender, args[1], 1, 30);
                if (major < 0) {
                    return true;
                }
            }
            if (args.length == 3) {
                minor = parseCount(sender, args[2], 1, 15);
                if (minor < 0) {
                    return true;
                }
            }
            World level = player.world();
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            int mj = major;
            int mn = minor;
            applyEdit(sender, player, () -> RegionEditor.torus(level, px, py, pz, mj, mn, template),
                    "bloques de toro");
            return true;
        }
    }

    /** //removenear &lt;bloque&gt; [radio]: quita todos los bloques de ese tipo alrededor de tu posición. */
    public static final class RemoveNearCommand extends CommandBase {
        public RemoveNearCommand() {
            super("/removenear", "Quita un tipo de bloque en un cubo alrededor de tu posición",
                    "//removenear <bloque> [radio]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || args.length > 2) {
                sendError(sender, "Uso: //removenear <bloque> [radio]");
                return true;
            }
            int radius = 10;
            if (args.length == 2) {
                radius = parseCount(sender, args[1], 1, 50);
                if (radius < 0) {
                    return true;
                }
            }
            Replace.Mask mask;
            Replace.BlockPattern air;
            try {
                mask = Replace.parseMask(args[0]);
                air = Replace.parsePattern(RegionEditor.AIR);
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
                return true;
            }
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            Region near = new Region(player.world(),
                    px - radius, py - radius, pz - radius, px + radius, py + radius, pz + radius);
            runEdit(sender, player, near, () -> RegionEditor.replaceWith(near, mask, air),
                    "bloques de " + args[0] + " quitados");
            return true;
        }
    }

    /**
     * Forma centrada en tu posición con la forma <bloque> [radio]. Sirve para //cube, //hcube, //dome, //ring y
     * //hpyramid, que solo cambian la operación de RegionEditor que usan.
     */
    public static final class PlayerShapeCommand extends CommandBase {
        /** Operación de RegionEditor: nivel, centro, radio y bloque. */
        public interface ShapeOp {
            RegionEditor.Edit apply(World level, int cx, int cy, int cz, int radius, Blk template);
        }

        private final String name;
        private final int defaultRadius;
        private final int maxRadius;
        private final String summary;
        private final ShapeOp op;

        public PlayerShapeCommand(String name, String description, int defaultRadius, int maxRadius,
                String summary, ShapeOp op) {
            super("/" + name, description, "//" + name + " <bloque> [radio]");
            this.name = name;
            this.defaultRadius = defaultRadius;
            this.maxRadius = maxRadius;
            this.summary = summary;
            this.op = op;
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1 || args.length > 2) {
                sendError(sender, "Uso: //" + name + " <bloque> [radio]");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            int radius = defaultRadius;
            if (args.length == 2) {
                radius = parseCount(sender, args[1], 1, maxRadius);
                if (radius < 0) {
                    return true;
                }
            }
            World level = player.world();
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            int r = radius;
            applyEdit(sender, player, () -> op.apply(level, px, py, pz, r, template), summary);
            return true;
        }
    }

    /** //erase: pone aire en toda la selección. */
    public static final class EraseCommand extends CommandBase {
        public EraseCommand() {
            super("/erase", "Borra (pone aire) en toda la selección", "//erase");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Blk air = RegionEditor.resolve(RegionEditor.AIR);
            if (air == null) {
                sendError(sender, "No se encontró el aire en PNX.");
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            runEdit(sender, player, region.get(), () -> RegionEditor.fill(region.get(), air), "bloques borrados");
            return true;
        }
    }

    /** //top y //bottom &lt;bloque&gt;: llena solo la capa superior o inferior de la selección. */
    public static final class LayerCommand extends CommandBase {
        private final boolean top;

        public LayerCommand(boolean top) {
            super(top ? "/top" : "/bottom",
                    top ? "Llena la capa superior de la selección" : "Llena la capa inferior de la selección",
                    top ? "//top <bloque>" : "//bottom <bloque>");
            this.top = top;
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sendError(sender, top ? "Uso: //top <bloque>" : "Uso: //bottom <bloque>");
                return true;
            }
            Blk template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sendError(sender, "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Region> region = requireRegion(sender, player);
            if (region.isEmpty()) {
                return true;
            }
            Region r = region.get();
            int y = top ? r.maxY() : r.minY();
            Region layer = new Region(r.level(), r.minX(), y, r.minZ(), r.maxX(), y, r.maxZ());
            runEdit(sender, player, layer, () -> RegionEditor.fill(layer, template),
                    top ? "bloques en la capa superior" : "bloques en la capa inferior");
            return true;
        }
    }

    /** //scatter &lt;bloque&gt; &lt;porcentaje&gt; [radio]: esparce bloques al azar en el aire alrededor de ti. */
    public static final class ScatterCommand extends CommandBase {
        public ScatterCommand() {
            super("/scatter", "Esparce un bloque al azar en el aire alrededor de tu posición",
                    "//scatter <bloque> <porcentaje> [radio]");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 2 || args.length > 3) {
                sendError(sender, "Uso: //scatter <bloque> <porcentaje> [radio]");
                return true;
            }
            int percent = parseCount(sender, args[1], 1, 100);
            if (percent < 0) {
                return true;
            }
            int radius = 5;
            if (args.length == 3) {
                radius = parseCount(sender, args[2], 1, 30);
                if (radius < 0) {
                    return true;
                }
            }
            String spec = percent == 100
                    ? "100%" + args[0]
                    : percent + "%" + args[0] + "," + (100 - percent) + "%" + RegionEditor.AIR;
            Replace.Mask airMask;
            Replace.BlockPattern pattern;
            try {
                airMask = Replace.parseMask(RegionEditor.AIR);
                pattern = Replace.parsePattern(spec);
            } catch (IllegalArgumentException e) {
                sendError(sender, e.getMessage());
                return true;
            }
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            Region near = new Region(player.world(),
                    px - radius, py - radius, pz - radius, px + radius, py + radius, pz + radius);
            runEdit(sender, player, near, () -> RegionEditor.replaceWith(near, airMask, pattern),
                    "bloques esparcidos (" + percent + "%)");
            return true;
        }
    }

    /** //info: muestra tu posición y los bloques bajo tus pies. */
    public static final class InfoCommand extends CommandBase {
        public InfoCommand() {
            super("/info", "Muestra tu posición y el bloque bajo tus pies", "//info");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            int px = player.blockX();
            int py = player.blockY();
            int pz = player.blockZ();
            World level = player.world();
            Blk below = level.block(px, py - 1, pz);
            Blk feet = level.block(px, py, pz);
            sender.send(OK + "Posición: " + px + ", " + py + ", " + pz);
            sender.send(OK + "Bajo tus pies: " + (below == null ? "desconocido" : below.id()));
            sender.send(OK + "En tus pies: " + (feet == null ? "desconocido" : feet.id()));
            return true;
        }
    }

    /** //itemid: muestra el id del item que tienes en la mano (y su metadato y nombre, si los tiene). */
    public static final class ItemIdCommand extends CommandBase {
        public ItemIdCommand() {
            super("/itemid", "Muestra el id del item que tienes en la mano", "//itemid");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            String[] lines = player.heldItemLines();
            if (lines.length == 0) {
                sendError(sender, "No tienes ningún item en la mano.");
                return true;
            }
            for (String line : lines) {
                sender.send(OK + line);
            }
            return true;
        }
    }

    /** Ejecuta una operación que no depende de la selección y la guarda en el historial. */
    private static void applyEdit(Actor sender, PlayerRef player, java.util.function.Supplier<Edit> op,
            String summary) {
        if (BatchJobs.isRunning(player.name())) {
            sendError(sender, BUSY);
            return;
        }
        try {
            Edit edit = op.get();
            History.push(player.name(), edit);
            sender.send(OK + fmt(edit.changed()) + " " + summary + " (revisados " + fmt(edit.scanned()) + ")");
        } catch (IllegalArgumentException e) {
            sendError(sender, e.getMessage());
        } catch (RuntimeException e) {
            sendInternalError(sender, e);
        }
    }

    // ---------- esquemas ----------

    /** //schem y //schematic: save, load, list, delete. */
    public static final class SchemCommand extends CommandBase {
        private static final String USAGE =
                "//%s <save|load|list|delete> [nombre[.schematic|.schem|.mcstructure]] [bloque_reparacion]";

        public SchemCommand(String name) {
            super("/" + name, "Guarda, carga, lista y borra esquemas", String.format(USAGE, name));
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            PlayerRef player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            File dataFolder = new File(Platform.host().pluginFolder());
            String action = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
            try {
                switch (action) {
                    case "list" -> {
                        List<String> names = Schematics.list(dataFolder);
                        sender.send(names.isEmpty()
                                ? OK + "No hay esquemas guardados."
                                : OK + "Esquemas: " + String.join(", ", names));
                    }
                    case "save" -> {
                        String name = requireName(sender, args);
                        if (name == null) {
                            return true;
                        }
                        Optional<Clipboard.Clip> clip = Clipboard.get(player.name());
                        if (clip.isEmpty()) {
                            sendError(sender, "El portapapeles está vacío. Usa //copy o //cut primero.");
                            return true;
                        }
                        Schematics.SaveResult result = Schematics.save(Schematics.spongeFile(dataFolder, name), clip.get());
                        sender.send(OK + "Esquema '" + name + ".schem' guardado ("
                                + fmt(clip.get().volume()) + " bloques).");
                        if (result.replacedWithStone() > 0) {
                            sendError(sender, fmt(result.replacedWithStone())
                                    + " bloques no tienen equivalente legacy y se guardaron como piedra.");
                        }
                        sender.send(OK + "Aviso: .schem conserva nombres/estados disponibles; todavía no restaura "
                                + "orientación completa, inventarios de cofres, textos de carteles ni entidades.");
                    }
                    case "load" -> {
                        String name = requireName(sender, args);
                        if (name == null) {
                            return true;
                        }
                        String requested = args[1].toLowerCase(Locale.ROOT);
                        Path classic = Schematics.file(dataFolder, name);
                        Path sponge = Schematics.spongeFile(dataFolder, name);
                        Path bedrock = Schematics.bedrockFile(dataFolder, name);
                        Path file;
                        if (requested.endsWith(Schematics.BEDROCK_EXTENSION)) {
                            file = bedrock;
                        } else if (requested.endsWith(Schematics.SPONGE_EXTENSION)) {
                            file = sponge;
                        } else if (requested.endsWith(Schematics.EXTENSION)) {
                            file = classic;
                        } else if (Files.exists(classic)) {
                            file = classic;
                        } else if (Files.exists(sponge)) {
                            file = sponge;
                        } else {
                            file = bedrock;
                        }
                        if (!Files.isRegularFile(file)) {
                            sendError(sender, "No existe el esquema '" + args[1] + "' en schematic/.");
                            return true;
                        }
                        String fixInput = args.length > 2 ? args[2] : RegionEditor.DEFAULT_FIX_BLOCK;
                        Blk fix = RegionEditor.resolve(fixInput);
                        if (fix == null) {
                            sendError(sender, "El bloque de reparación no existe en PNX: " + fixInput);
                            return true;
                        }
                        Schematics.LoadResult result = Schematics.load(file, fix);
                        Clipboard.set(player.name(), result.clip());
                        sender.send(OK + "Esquema '" + file.getFileName() + "' cargado desde "
                                + result.format() + " en el portapapeles ("
                                + fmt(result.clip().volume()) + " bloques). Usa //paste para pegarlo.");
                        sender.send(OK + "Aviso: el portapapeles actual no restaura orientación, estados, "
                                + "inventarios de cofres, textos de carteles ni entidades.");
                        if (result.repaired() > 0) {
                            String ids = String.join(", ", result.unknownIds().stream().limit(10).toList());
                            sendError(sender, "Se conservaron " + fmt(result.repaired())
                                    + " bloques sin equivalencia y se omitirán al pegar; no se sustituyeron por piedra"
                                    + " (ids: " + ids + (result.unknownIds().size() > 10 ? ", ..." : "") + ")");
                        }
                    }
                    case "delete" -> {
                        String name = requireName(sender, args);
                        if (name == null) {
                            return true;
                        }
                        boolean classicDeleted = Files.deleteIfExists(Schematics.file(dataFolder, name));
                        boolean spongeDeleted = Files.deleteIfExists(Schematics.spongeFile(dataFolder, name));
                        boolean bedrockDeleted = Files.deleteIfExists(Schematics.bedrockFile(dataFolder, name));
                        sender.send(classicDeleted || spongeDeleted || bedrockDeleted
                                ? OK + "Esquema '" + name + "' borrado."
                                : ERR + "No existe el esquema '" + name + "'.");
                    }
                    default -> sender.send(ERR + "Uso: " + String.format(USAGE, commandLabel));
                }
            } catch (IOException e) {
                sendError(sender, "Error al leer o escribir el esquema: " + e.getMessage());
            }
            return true;
        }

        /** Acepta un nombre con o sin extensión, pero evita rutas fuera de schematic/. */
        private static String requireName(Actor sender, String[] args) {
            if (args.length < 2) {
                sendError(sender, "Falta el nombre del esquema.");
                return null;
            }
            String name = args[1];
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.endsWith(Schematics.EXTENSION)) {
                name = name.substring(0, name.length() - Schematics.EXTENSION.length());
            } else if (lower.endsWith(Schematics.SPONGE_EXTENSION)) {
                name = name.substring(0, name.length() - Schematics.SPONGE_EXTENSION.length());
            } else if (lower.endsWith(Schematics.BEDROCK_EXTENSION)) {
                name = name.substring(0, name.length() - Schematics.BEDROCK_EXTENSION.length());
            }
            if (!Schematics.isValidName(name)) {
                sendError(sender, "Nombre inválido: usa solo letras, números, '_' o '-' (máximo 64).");
                return null;
            }
            return name;
        }
    }

    // ---------- ayuda ----------

    public static final class FaweHelpCommand extends CommandBase {
        public FaweHelpCommand() {
            super("/fawehelp", "Lista los comandos de FastAsyncWorldEdit-PNX", "//fawehelp");
        }

        @Override
        public boolean execute(Actor sender, String commandLabel, String[] args) {
            sender.send(OK + "Comandos disponibles:");
            sender.send("  //pos1, //pos2 - marcar la selección");
            sender.send("  //size - tamaño de la selección");
            sender.send("  //set <bloque> - rellenar la selección");
            sender.send("  //replace [de] <a> - reemplazar bloques (de: bloque, lista, *, !bloque; a: bloque o 50%bloque,50%otro)");
            sender.send("  //walls <bloque> - paredes laterales");
            sender.send("  //count <bloque> - contar bloques");
            sender.send("  //fixblock [-t] [bloque] - reparar bloques rotos: id original, vecinos o cobblestone (-t: solo árboles)");
            sender.send("  //worldfix [-s] [mundo] - analizar un mundo (o la selección con -s) y listar los bloques rotos (no cambia nada)");
            sender.send("  //worldfix [mundo] fix [bloque] - reparar los bloques rotos de todo el mundo (sin bloque: nombre original o cobblestone; //undo lo deshace)");
            sender.send("  //copy, //cut, //paste - portapapeles");
            sender.send("  //undo [n] - deshacer la última operación (o las n últimas)");
            sender.send("  //redo [n] - rehacer la última operación deshecha (o las n últimas)");
            sender.send("  //replacenear <radio> [de] <a> - reemplazar bloques en un cubo alrededor de ti");
            sender.send("  //rotate <90|180|270> - girar el portapapeles");
            sender.send("  //flipclip <x|y|z> - voltear el portapapeles");
            sender.send("  //clearclipboard - borrar el portapapeles");
            sender.send("  //extinguish [radio] - apagar fuego alrededor de ti (radio 20 por defecto)");
            sender.send("  //snow [radio] - capas de nieve sobre la superficie alrededor de ti (radio 10 por defecto)");
            sender.send("  //smooth [iteraciones] - suavizar la superficie de la selección");
            sender.send("  //pyramid <bloque> [tamaño] - pirámide centrada en ti (tamaño 5 por defecto)");
            sender.send("  //thaw [radio] - derretir hielo y quitar nieve alrededor de ti (radio 10 por defecto)");
            sender.send("  //clearhistory - borrar el historial de //undo y //redo");
            sender.send("  //cancel - cancelar la operación por lotes en curso");
            sender.send("  //hsphere <bloque> [radio] - esfera hueca centrada en ti (radio 3 por defecto)");
            sender.send("  //hcyl <bloque> [radio] - cilindro hueco centrado en ti (radio 3 por defecto)");
            sender.send("  //cone <bloque> [radio] [altura] - cono con la base a tus pies (5 y 10 por defecto)");
            sender.send("  //outline <bloque> - bloques en las aristas de la selección");
            sender.send("  //torus <bloque> [radio mayor] [radio menor] - dona horizontal centrada en ti (5 y 2 por defecto)");
            sender.send("  //removenear <bloque> [radio] - quitar un tipo de bloque alrededor de ti (radio 10 por defecto)");
            sender.send("  //cube <bloque> [radio] - cubo sólido centrado en ti (radio 3 por defecto)");
            sender.send("  //hcube <bloque> [radio] - cubo hueco centrado en ti (radio 3 por defecto)");
            sender.send("  //dome <bloque> [radio] - cúpula sólida sobre tus pies (radio 5 por defecto)");
            sender.send("  //ring <bloque> [radio] - anillo plano a tu altura, grosor 1 (radio 5 por defecto)");
            sender.send("  //hpyramid <bloque> [tamaño] - pirámide hueca centrada en ti (tamaño 5 por defecto)");
            sender.send("  //erase - pone aire en toda la selección");
            sender.send("  //top <bloque> - llena la capa superior de la selección");
            sender.send("  //bottom <bloque> - llena la capa inferior de la selección");
            sender.send("  //scatter <bloque> <porcentaje> [radio] - esparce bloques al azar en el aire (radio 5 por defecto)");
            sender.send("  //info - muestra tu posición y el bloque bajo tus pies");
            sender.send("  //itemid - muestra el id del item en la mano (texto, numérica, bloque, metadato y nombre)");
            sender.send("  //fawehelp - muestra esta lista");
            sender.send("  //move <cantidad> <n|s|e|w|u|d> - mover la selección");
            sender.send("  //stack <cantidad> <n|s|e|w|u|d> - repetir la selección");
            sender.send("  //overlay <bloque> - poner un bloque sobre la superficie");
            sender.send("  //distr - tipos de bloque de la selección");
            sender.send("  //removeabove|removebelow <capas> - borrar capas encima o debajo");
            sender.send("  //drain [radio] - quitar agua y lava alrededor");
            sender.send("  //naturalize - césped, tierra y piedra por columna");
            sender.send("  //green - tierra expuesta al cielo se vuelve césped");
            sender.send("  //fill <bloque> [radio] [profundidad] - rellena huecos bajo tu posición");
            sender.send("  //wand - hacha de selección (click izquierdo = pos1, derecho = pos2)");
            sender.send("  //sphere <bloque> [radio] - esfera centrada en tu posición");
            sender.send("  //cyl <bloque> [radio] [altura] - cilindro desde tu posición hacia arriba (radio máximo 120; volumen máximo 1.000.000)");
            sender.send("  //hollow - vaciar el interior de la selección");
            sender.send("  //flip <x|y|z> - reflejar la selección");
            sender.send("  //up [-f] [-n] <distancia> - subir (cristal bajo los pies; -n sin cristal, -f vuelo)");
            sender.send("  /mv create <nombre> void [bloque] - crear un mundo vacío con un bloque en el centro");
            sender.send("  /mv create <nombre> trapping chunk [bloque] - crear un mundo con el chunk (0, 0) lleno de bedrock hasta y=-1");
            sender.send("  /mv tp <mundo> - ir al spawn de un mundo (lo carga si está en worlds/)");
            sender.send("  //symmetry <1|2|3|off> - simetría: 1 norte-sur, 2 este-oeste, 3 los cuatro; clic derecho fija el centro");
            sender.send("  //expand|contract <cantidad> <n|s|e|w|u|d> - agranda o reduce la selección");
            sender.send("  //shift <cantidad> <n|s|e|w|u|d> - mueve la selección sin mover bloques");
            sender.send("  //desel - quita la selección");
            sender.send("  //center <bloque> - coloca un bloque en el centro de la selección");
            sender.send("  //faces <bloque> - caras completas de la selección (laterales, techo y suelo)");
            sender.send("  //line <bloque> - línea de bloques entre pos1 y pos2");
            sender.send("  //brush <bloque> [radio] [esfera|cilindro|cubo] - brocha (clic derecho)");
            sender.send("  //schem save|load|list|delete <nombre> - esquemas (también //schematic)");
            return true;
        }
    }
}
