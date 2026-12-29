package ru.kuzya.auction;

import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

/** Клик по NPC-аукционисту открывает аукцион. */
public final class NpcListener implements Listener {
    private final KuzyaAuction pl;

    public NpcListener(KuzyaAuction pl) {
        this.pl = pl;
    }

    @EventHandler
    public void onClick(PlayerInteractEntityEvent e) {
        Entity en = e.getRightClicked();
        if (!en.getPersistentDataContainer().has(pl.npcKey(), PersistentDataType.BYTE)) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        pl.gui().open(e.getPlayer());
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(pl.npcKey(), PersistentDataType.BYTE)) e.setCancelled(true);
    }
}
