package com.fastasyncworldedit.pnx.platform;

/** Clic con un ítem sobre un bloque. Quien lo recibe puede cancelar el evento del servidor con {@link #cancel()}. */
public final class Interact {

    public enum Action {
        LEFT_CLICK_BLOCK,
        RIGHT_CLICK_BLOCK,
        OTHER
    }

    private final PlayerRef player;
    private final World world;
    private final int x;
    private final int y;
    private final int z;
    private final Action action;
    private final String itemId;
    private final String itemName;
    private final int[] face;
    private boolean cancelled;

    /**
     * @param face desplazamiento de la cara clicada {dx, dy, dz} (p. ej. {0, 1, 0} para la de arriba), o null si no
     *             hay cara
     */
    public Interact(PlayerRef player, World world, int x, int y, int z, Action action, String itemId,
            String itemName, int[] face) {
        this.player = player;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.action = action;
        this.itemId = itemId;
        this.itemName = itemName;
        this.face = face == null ? null : face.clone();
    }

    public PlayerRef player() {
        return player;
    }

    public World world() {
        return world;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public Action action() {
        return action;
    }

    /** Id del ítem en la mano, o null si no tiene. */
    public String itemId() {
        return itemId;
    }

    /** Nombre personalizado del ítem en la mano, o null. */
    public String itemName() {
        return itemName;
    }

    /** Desplazamiento de la cara clicada {dx, dy, dz}, o null si no hay cara. */
    public int[] face() {
        return face == null ? null : face.clone();
    }

    public void cancel() {
        this.cancelled = true;
    }

    public boolean cancelled() {
        return cancelled;
    }
}
