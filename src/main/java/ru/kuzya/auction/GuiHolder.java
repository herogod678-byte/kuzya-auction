package ru.kuzya.auction;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Метка для наших меню. */
public final class GuiHolder implements InventoryHolder {
    public final String type;
    public final String data;
    private Inventory inv;

    public GuiHolder(String type, String data) {
        this.type = type;
        this.data = data;
    }

    public void setInventory(Inventory inv) {
        this.inv = inv;
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }
}
