package ru.kuzya.auction;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/** Аукцион игроков: лоты, скупка, хранилище. Экономику берёт из KuzyaShop. */
public final class KuzyaAuction extends JavaPlugin {
    private Eco eco;
    private Auction auction;
    private AuctionGui gui;
    private NamespacedKey npcKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Plugin shop = getServer().getPluginManager().getPlugin("KuzyaShop");
        if (shop == null) {
            getLogger().severe("Не найден плагин KuzyaShop (из него берутся коины и $). Аукцион выключен.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            eco = new Eco(shop);
        } catch (ReflectiveOperationException ex) {
            getLogger().severe("Не удалось подключиться к экономике KuzyaShop: " + ex
                    + ". Обнови KuzyaShop до последней версии.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        npcKey = new NamespacedKey(this, "auction_npc");
        auction = new Auction(this);
        gui = new AuctionGui(this, auction);
        getServer().getPluginManager().registerEvents(auction, this);
        getServer().getPluginManager().registerEvents(gui, this);
        getServer().getPluginManager().registerEvents(new NpcListener(this), this);

        PluginCommand ah = getCommand("ah");
        if (ah != null) {
            AhCmd ac = new AhCmd(this);
            ah.setExecutor(ac);
            ah.setTabCompleter(ac);
        }
        Bukkit.getScheduler().runTaskTimer(this, () -> auction.tick(), 400L, 400L);
        Bukkit.getScheduler().runTaskTimer(this, () -> auction.saveIfDirty(), 100L, 100L);
        getLogger().info("KuzyaAuction включён.");
    }

    @Override
    public void onDisable() {
        if (auction != null) auction.save();
    }

    public Eco eco() { return eco; }
    public Auction auction() { return auction; }
    public AuctionGui gui() { return gui; }
    public NamespacedKey npcKey() { return npcKey; }

    public static boolean isAdmin(Player p) {
        return p.hasPermission("auction.admin") || p.hasPermission("shop.admin");
    }
}
