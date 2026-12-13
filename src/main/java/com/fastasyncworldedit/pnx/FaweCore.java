package com.fastasyncworldedit.pnx;

import com.fastasyncworldedit.pnx.platform.Host;
import com.fastasyncworldedit.pnx.platform.Interact;
import com.fastasyncworldedit.pnx.platform.PlayerRef;
import com.fastasyncworldedit.pnx.platform.Platform;

import java.io.IOException;
import java.nio.file.Files;

/**
 * Arranque y eventos del núcleo, iguales en todos los servidores. Cada servidor llama a {@link #enable(Host)} al
 * habilitarse y reenvía sus eventos a {@link #interact(Interact)} y {@link #quit(PlayerRef)}.
 */
public final class FaweCore {

    private FaweCore() {
    }

    public static void enable(Host host) {
        Platform.install(host);
        try {
            Files.createDirectories(Schematics.folder(new java.io.File(host.pluginFolder())));
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo crear la carpeta schematic/ de FAWE", e);
        }
        for (com.fastasyncworldedit.pnx.platform.Cmd command : Commands.all()) {
            host.register(command);
        }
        host.log("FastAsyncWorldEdit habilitado. Escribe //fawehelp para ver los comandos.");
    }

    /** Clic con un ítem sobre un bloque: primero la hacha de selección, luego la brocha. */
    public static void interact(Interact interact) {
        WandListener.handle(interact);
        BrushListener.handle(interact);
    }

    /** Un jugador se fue: se libera lo que se guardaba por su nombre. */
    public static void quit(PlayerRef player) {
        SessionListener.quit(player);
    }
}
