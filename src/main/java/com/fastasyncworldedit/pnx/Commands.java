package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.RegionEditor.Result;
import com.fastasyncworldedit.pnx.Selections.Point;
import com.fastasyncworldedit.pnx.Selections.Region;
import org.powernukkitx.Player;
import org.powernukkitx.block.Block;
import org.powernukkitx.command.Command;
import org.powernukkitx.command.CommandSender;

import java.util.Optional;

/**
 * Comandos del plugin. Mensajes en español.
 */
public final class Commands {

    private static final String OK = "§a[FAWE] §r";
    private static final String ERR = "§c[FAWE] §r";

    private Commands() {
    }

    private static Player requirePlayer(CommandSender sender) {
        if (!sender.isPlayer()) {
            sender.sendMessage(ERR + "Este comando solo puede usarlo un jugador.");
            return null;
        }
        return sender.asPlayer();
    }

    private static String fmt(long n) {
        return String.format("%,d", n);
    }

    private static void sendRegionError(CommandSender sender) {
        sender.sendMessage(ERR + "Define pos1 y pos2 en el mismo mundo primero (//pos1 y //pos2).");
    }

    public static final class Pos1Command extends Command {
        public Pos1Command() {
            super("pos1", "Marca la posición 1 en tu posición actual", "/pos1");
        }

        @Override
        public boolean execute(CommandSender sender, String commandLabel, String[] args) {
            Player player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Point p = new Point(player.getLevel(), player.getFloorX(), player.getFloorY(), player.getFloorZ());
            Selections.setPos1(player.getName(), p);
            sender.sendMessage(OK + "Posición 1: " + p.x() + ", " + p.y() + ", " + p.z());
            return true;
        }
    }

    public static final class Pos2Command extends Command {
        public Pos2Command() {
            super("pos2", "Marca la posición 2 en tu posición actual", "/pos2");
        }

        @Override
        public boolean execute(CommandSender sender, String commandLabel, String[] args) {
            Player player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            Point p = new Point(player.getLevel(), player.getFloorX(), player.getFloorY(), player.getFloorZ());
            Selections.setPos2(player.getName(), p);
            sender.sendMessage(OK + "Posición 2: " + p.x() + ", " + p.y() + ", " + p.z());
            return true;
        }
    }

    public static final class SetCommand extends Command {
        public SetCommand() {
            super("set", "Rellena la selección con un bloque", "/set <bloque>");
        }

        @Override
        public boolean execute(CommandSender sender, String commandLabel, String[] args) {
            Player player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ERR + "Uso: /set <bloque>");
                return true;
            }
            Block template = RegionEditor.resolve(args[0]);
            if (template == null) {
                sender.sendMessage(ERR + "Bloque desconocido para PNX: " + args[0]);
                return true;
            }
            Optional<Region> region = Selections.region(player.getName());
            if (region.isEmpty()) {
                sendRegionError(sender);
                return true;
            }
            try {
                Result result = RegionEditor.fill(region.get(), template);
                sender.sendMessage(OK + fmt(result.changed()) + " bloques cambiados a " + args[0]
                        + " (de " + fmt(result.scanned()) + ")");
            } catch (IllegalArgumentException e) {
                sender.sendMessage(ERR + e.getMessage());
            }
            return true;
        }
    }

    public static final class FixBlockCommand extends Command {
        public FixBlockCommand() {
            super("fixblock", "Reemplaza bloques con id no válido o bugueados en la selección",
                    "/fixblock [bloque]");
        }

        @Override
        public boolean execute(CommandSender sender, String commandLabel, String[] args) {
            Player player = requirePlayer(sender);
            if (player == null) {
                return true;
            }
            String input = args.length > 0 ? args[0] : RegionEditor.DEFAULT_FIX_BLOCK;
            Block replacement = RegionEditor.resolve(input);
            if (replacement == null) {
                sender.sendMessage(ERR + "El bloque de reemplazo no existe en PNX: " + input);
                return true;
            }
            Optional<Region> region = Selections.region(player.getName());
            if (region.isEmpty()) {
                sendRegionError(sender);
                return true;
            }
            try {
                Result result = RegionEditor.fixBroken(region.get(), replacement);
                sender.sendMessage(OK + "Reparados " + fmt(result.changed()) + " bloques con id no válido por "
                        + input + " (revisados " + fmt(result.scanned()) + ")");
            } catch (IllegalArgumentException e) {
                sender.sendMessage(ERR + e.getMessage());
            }
            return true;
        }
    }
}
