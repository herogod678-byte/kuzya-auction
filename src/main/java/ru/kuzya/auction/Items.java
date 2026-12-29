package ru.kuzya.auction;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Мелкие помощники для предметов меню. */
final class Items {
    private Items() {}

    /** Копия предмета с дополнительными строками описания. */
    static ItemStack withLore(ItemStack base, List<String> extra) {
        ItemStack it = base.clone();
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        for (String l : extra) lore.add(T.c(l));
        meta.lore(lore);
        it.setItemMeta(meta);
        return it;
    }

    static ItemStack simple(Material m, String name, String... lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta mt = i.getItemMeta();
        mt.displayName(T.c(name));
        if (lore.length > 0) {
            List<Component> l = new ArrayList<>();
            for (String s : lore) l.add(T.c(s));
            mt.lore(l);
        }
        i.setItemMeta(mt);
        return i;
    }

    static ItemStack pane(Material m) {
        return simple(m, " ");
    }

    static ItemStack filler() {
        return simple(Material.GRAY_STAINED_GLASS_PANE, " ");
    }
}
