package com.fastasyncworldedit.pnx;

import org.powernukkitx.item.Item;

/**
 * La hacha de selección (//wand). Se identifica por su id y su nombre personalizado.
 */
public final class Wand {

    public static final String ITEM_ID = "minecraft:wooden_axe";
    public static final String NAME = "§6Hacha FAWE";

    private Wand() {
    }

    public static Item create() {
        Item item = Item.get(ITEM_ID);
        item.setCustomName(NAME);
        return item;
    }

    public static boolean isWand(Item item) {
        return item != null && !item.isNull()
                && ITEM_ID.equals(item.getId())
                && item.hasCustomName()
                && NAME.equals(item.getCustomName());
    }
}
