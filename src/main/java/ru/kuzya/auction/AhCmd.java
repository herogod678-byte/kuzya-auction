package ru.kuzya.auction;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.persistence.PersistentDataType;

/** /ah — открыть аукцион (КУЗЯ удалённо), /ah sell ЦЕНА [кол-во] — выставить предмет из руки. */
public final class AhCmd implements CommandExecutor, TabCompleter {
    private final KuzyaAuction pl;

    public AhCmd(KuzyaAuction pl) {
        this.pl = pl;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage(T.m("&cТолько для игроков."));
            return true;
        }
        Auction au = pl.auction();
        if (a.length > 0 && a[0].equalsIgnoreCase("npc")) {
            npc(p, a);
            return true;
        }
        if (!au.canUse(p)) {
            p.sendMessage(T.m(Auction.NEED_NPC));
            return true;
        }
        if (a.length == 0) {
            pl.gui().open(p);
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("sell") || sub.equals("продать")) {
            if (a.length < 2) {
                p.sendMessage(T.m("&eИспользуй: &f/ah sell ЦЕНА [количество] &7— цена за весь лот, только в коинах. "
                        + "Пример: &f/ah sell 500 16"));
                return true;
            }
            int amount = 0;
            for (int i = 2; i < a.length; i++) {
                try {
                    amount = Integer.parseInt(a[i]);
                } catch (NumberFormatException ex) {
                    p.sendMessage(T.m("&cНе понял «" + a[i] + "». Пример: /ah sell 500 16"));
                    return true;
                }
            }
            Auction.Price price = au.parsePrice(a[1], false, true);
            if (price.err != null) {
                p.sendMessage(T.m("&c" + price.err));
                return true;
            }
            String err = au.sell(p, price, amount);
            if (err != null) p.sendMessage(T.m("&c" + err));
            return true;
        }
        p.sendMessage(T.m("&6Аукцион:"));
        p.sendMessage(T.m("&e/ah &7— открыть аукцион (удалённо — только КУЗЯ, остальным — у аукциониста на спавне)"));
        p.sendMessage(T.m("&e/ah sell ЦЕНА [кол-во] &7— выставить предмет из руки. Цена только в коинах (&f500&7)"));
        if (KuzyaAuction.isAdmin(p)) {
            p.sendMessage(T.m("&e/ah npc create &7— создать NPC-аукциониста на своём месте"));
            p.sendMessage(T.m("&e/ah npc remove &7— удалить ближайшего аукциониста (до 5 блоков)"));
        }
        p.sendMessage(T.m("&7Скупка (коины или $): в меню «Скупка» нажми «Создать скупку» и напиши название предмета в чат."));
        return true;
    }

    private void npc(Player p, String[] a) {
        if (!KuzyaAuction.isAdmin(p)) {
            p.sendMessage(T.m("&cУ тебя нет прав на это."));
            return;
        }
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
        if (sub.equals("create")) {
            Location loc = p.getLocation();
            loc.setYaw(loc.getYaw() + 180f);
            Villager v = (Villager) p.getWorld().spawnEntity(loc, EntityType.VILLAGER);
            v.setAI(false);
            v.setInvulnerable(true);
            v.setSilent(true);
            v.setPersistent(true);
            v.setRemoveWhenFarAway(false);
            v.setCollidable(false);
            v.setCustomNameVisible(true);
            v.customName(T.m(pl.getConfig().getString("npc.name", "&b&lАукционист")));
            String prof = pl.getConfig().getString("npc.profession", "CARTOGRAPHER").toLowerCase(Locale.ROOT);
            Villager.Profession pr = Registry.VILLAGER_PROFESSION.get(NamespacedKey.minecraft(prof));
            if (pr != null) v.setProfession(pr);
            v.getPersistentDataContainer().set(pl.npcKey(), PersistentDataType.BYTE, (byte) 1);
            p.sendMessage(T.m("&aАукционист создан. Клик по нему откроет аукцион."));
        } else if (sub.equals("remove")) {
            for (Entity e : p.getNearbyEntities(5, 5, 5)) {
                if (e.getPersistentDataContainer().has(pl.npcKey(), PersistentDataType.BYTE)) {
                    e.remove();
                    p.sendMessage(T.m("&aАукционист удалён."));
                    return;
                }
            }
            p.sendMessage(T.m("&cРядом (5 блоков) нет аукциониста."));
        } else {
            p.sendMessage(T.m("&eИспользуй: &f/ah npc create &eили &f/ah npc remove"));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1 && "sell".startsWith(a[0].toLowerCase(Locale.ROOT))) out.add("sell");
        if (a.length == 1 && "npc".startsWith(a[0].toLowerCase(Locale.ROOT)) && s.hasPermission("shop.admin")) out.add("npc");
        if (a.length == 2 && a[0].equalsIgnoreCase("npc") && s.hasPermission("shop.admin")) {
            out.add("create");
            out.add("remove");
        }
        return out;
    }
}
