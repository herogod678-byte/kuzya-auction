package ru.kuzya.auction;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Аукцион игроков: лоты на продажу, скупка, хранилище, уведомления. Вся логика и данные. */
public final class Auction implements Listener {
    // ---------- Данные ----------

    static final class Lot {
        int id;
        UUID seller;
        String sellerName;
        ItemStack item;
        boolean donate;
        long price;      // коины или центы за весь лот
        long expires;
    }

    static final class Order {
        int id;
        UUID owner;
        String ownerName;
        Material mat;
        boolean donate;
        long unit;       // коины или центы за 1 шт.
        int total;
        int filled;

        int remaining() { return total - filled; }
    }

    static final class Stored {
        int id;
        UUID owner;
        ItemStack item;
        long expires;    // 0 — не удаляется
    }

    /** Что игрок сейчас вводит в чат. */
    static final class Prompt {
        final String type; // sell, search, qty, price
        final long at = System.currentTimeMillis();

        Prompt(String type) {
            this.type = type;
        }
    }

    /** Черновик скупки. */
    static final class Draft {
        Material mat;
        int qty = 1;
        long unit = 0;
        boolean donate = false;
    }

    static final class Price {
        boolean donate;
        long v;
        String err;
    }

    private final KuzyaAuction pl;
    private final File file;
    private final Map<Integer, Lot> lots = new LinkedHashMap<>();
    private final Map<Integer, Order> orders = new LinkedHashMap<>();
    private final Map<UUID, List<Stored>> storage = new HashMap<>();
    private final Map<UUID, List<String>> notes = new HashMap<>();
    private final Map<UUID, Prompt> prompts = new HashMap<>();
    private final Map<UUID, Draft> drafts = new HashMap<>();
    private int nextId = 1;
    private boolean dirty;
    private AuctionGui gui;

    public Auction(KuzyaAuction pl) {
        this.pl = pl;
        this.file = new File(pl.getDataFolder(), "auction.yml");
        RuNames.load(pl);
        load();
    }

    void setGui(AuctionGui g) { this.gui = g; }

    Map<Integer, Lot> lots() { return lots; }
    Map<Integer, Order> orders() { return orders; }
    Map<UUID, Prompt> prompts() { return prompts; }
    Map<UUID, Draft> drafts() { return drafts; }

    List<Stored> storageOf(UUID id) {
        return storage.computeIfAbsent(id, k -> new ArrayList<>());
    }

    // ---------- Настройки ----------

    int lotHours() { return pl.getConfig().getInt("auction.lot-hours", 24); }
    int storageHours() { return pl.getConfig().getInt("auction.storage-hours", 24); }
    int maxOrderAmount() { return pl.getConfig().getInt("auction.max-order-amount", 2304); }
    double radius() { return pl.getConfig().getDouble("auction.npc-radius", 8); }

    int lotLimit(Player p) {
        String g = Groups.of(p);
        int def = switch (g) {
            case "kuzya" -> 15;
            case "premium" -> 12;
            case "vip" -> 10;
            default -> 7;
        };
        return pl.getConfig().getInt("auction.lot-limits." + g, def);
    }

    int orderLimit(Player p) {
        String g = Groups.of(p);
        int def = switch (g) {
            case "kuzya" -> 12;
            case "premium" -> 9;
            case "vip" -> 7;
            default -> 5;
        };
        return pl.getConfig().getInt("auction.order-limits." + g, def);
    }

    Set<Material> banned() {
        Set<Material> s = new HashSet<>();
        List<String> l = pl.getConfig().getStringList("auction.blacklist");
        if (l.isEmpty()) {
            l = List.of("BEDROCK", "BARRIER", "COMMAND_BLOCK", "CHAIN_COMMAND_BLOCK", "REPEATING_COMMAND_BLOCK",
                    "STRUCTURE_BLOCK", "STRUCTURE_VOID", "JIGSAW", "DEBUG_STICK", "KNOWLEDGE_BOOK", "LIGHT");
        }
        for (String n : l) {
            Material m = Material.matchMaterial(n);
            if (m != null) s.add(m);
        }
        return s;
    }

    // ---------- Доступ: у NPC или удалённо (КУЗЯ) ----------

    boolean canRemote(Player p) {
        return p.hasPermission("auction.remote") || p.hasPermission("region.tier.kuzya") || KuzyaAuction.isAdmin(p);
    }

    boolean nearNpc(Player p) {
        double r = radius();
        for (Entity e : p.getNearbyEntities(r, r, r)) {
            Byte t = e.getPersistentDataContainer().get(pl.npcKey(), PersistentDataType.BYTE);
            if (t != null) return true;
        }
        return false;
    }

    boolean canUse(Player p) {
        return canRemote(p) || nearNpc(p);
    }

    static final String NEED_NPC = "&cАукцион доступен только рядом с аукционистом на спавне. "
            + "Удалённый доступ по команде /ah — привилегия КУЗЯ.";

    // ---------- Текст ----------

    String itemName(ItemStack it) {
        if (it.hasItemMeta() && it.getItemMeta().hasDisplayName()) {
            return PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName());
        }
        return RuNames.name(it.getType());
    }

    String priceText(boolean donate, long v) {
        return donate ? pl.eco().donateText(v) : pl.eco().coinsText(v);
    }

    static String timeLeft(long ms) {
        return fmtTime(Math.max(0, ms));
    }

    static String fmtTime(long ms) {
        long min = Math.max(1, ms / 60_000L + 1);
        if (min >= 60) return (min / 60) + " ч " + (min % 60) + " мин";
        return min + " мин";
    }

    // ---------- Парсинг цены ----------

    Price parsePrice(String s, boolean defDonate) {
        return parsePrice(s, defDonate, false);
    }

    /** coinsOnly — для продажи лотов: только коины, доллары запрещены. */
    Price parsePrice(String s, boolean defDonate, boolean coinsOnly) {
        Price r = new Price();
        String t = s.trim().toLowerCase(Locale.ROOT);
        boolean usd = t.contains("$") || t.contains("usd") || t.contains("дол") || t.contains("бакс");
        if (coinsOnly && usd) {
            r.err = "Продавать предметы можно только за коины. Доллары ($) доступны только в скупке.";
            return r;
        }
        t = t.replaceAll("[^0-9.,]", "").replace(',', '.');
        if (t.isEmpty()) {
            r.err = coinsOnly ? "Введи цену в коинах — целое число. Пример: 500."
                    : "Введи число. Пример: 500 (коины) или 1.50$ (доллары).";
            return r;
        }
        r.donate = usd || defDonate;
        try {
            if (r.donate) {
                BigDecimal bd = new BigDecimal(t).stripTrailingZeros();
                if (bd.scale() > 2) {
                    r.err = "В долларах не больше 2 знаков после запятой (минимум $0.01).";
                    return r;
                }
                long cents = bd.movePointRight(2).setScale(0).longValueExact();
                if (cents < 1) {
                    r.err = "Минимальная цена — $0.01.";
                    return r;
                }
                if (cents > 10_000_000L) {
                    r.err = "Слишком большая цена.";
                    return r;
                }
                r.v = cents;
            } else {
                BigDecimal bd = new BigDecimal(t).stripTrailingZeros();
                if (bd.scale() > 0) {
                    r.err = coinsOnly ? "Цена в коинах — только целое число. Пример: 500."
                            : "Коины — только целые числа. Для долларов добавь $: например 1.50$.";
                    return r;
                }
                long v = bd.longValueExact();
                if (v < 1) {
                    r.err = "Минимальная цена — 1 коин.";
                    return r;
                }
                if (v > 1_000_000_000_000L) {
                    r.err = "Слишком большая цена.";
                    return r;
                }
                r.v = v;
            }
        } catch (NumberFormatException | ArithmeticException ex) {
            r.err = "Не понял число. Пример: 500 или 1.50$.";
        }
        return r;
    }

    // ---------- Уведомления ----------

    void notify(UUID id, String text) {
        Player p = Bukkit.getPlayer(id);
        if (p != null && p.isOnline()) {
            p.sendMessage(T.m(text));
            p.sendActionBar(T.m(text));
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        } else {
            notes.computeIfAbsent(id, k -> new ArrayList<>()).add(text);
            if (notes.get(id).size() > 40) notes.get(id).remove(0);
        }
        dirty = true;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!p.isOnline()) return;
            List<String> n = notes.remove(p.getUniqueId());
            if (n != null) {
                dirty = true;
                p.sendMessage(T.m("&6[Аукцион] &fПока тебя не было:"));
                for (String s : n) p.sendMessage(T.m(s));
            }
            int st = storageOf(p.getUniqueId()).size();
            if (st > 0) p.sendMessage(T.m("&6[Аукцион] &fВ твоём хранилище предметов: &e" + st
                    + "&f. Забери их у аукциониста" + (canRemote(p) ? " или через /ah" : "") + "."));
        }, 80L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        prompts.remove(e.getPlayer().getUniqueId());
        drafts.remove(e.getPlayer().getUniqueId());
    }

    /** Ввод в чат (цена, поиск предмета, количество): сообщение не уходит в общий чат. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        Prompt pr = prompts.get(p.getUniqueId());
        if (pr == null) return;
        if (System.currentTimeMillis() - pr.at > 180_000L) {
            prompts.remove(p.getUniqueId());
            return;
        }
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Bukkit.getScheduler().runTask(pl, () -> {
            if (p.isOnline() && prompts.get(p.getUniqueId()) == pr) gui.handlePrompt(p, pr, text);
        });
    }

    // ---------- Операции ----------

    private int countLots(UUID id) {
        int n = 0;
        for (Lot l : lots.values()) if (l.seller.equals(id)) n++;
        return n;
    }

    private int countOrders(UUID id) {
        int n = 0;
        for (Order o : orders.values()) if (o.owner.equals(id)) n++;
        return n;
    }

    /** Выставить предмет из руки. Возвращает текст ошибки или null. */
    String sell(Player p, Price pr, int amount) {
        if (pr.donate) return "Продавать предметы можно только за коины. Доллары ($) доступны только в скупке.";
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) return "Возьми предмет в руку.";
        if (banned().contains(hand.getType())) return "Этот предмет нельзя продавать на аукционе.";
        if (countLots(p.getUniqueId()) >= lotLimit(p)) {
            return "Лимит лотов достигнут: " + lotLimit(p) + " (" + Groups.title(pl, Groups.of(p))
                    + "). Сними старый лот или дождись продажи.";
        }
        int n = amount <= 0 || amount > hand.getAmount() ? hand.getAmount() : amount;
        ItemStack sold = hand.clone();
        sold.setAmount(n);
        if (n >= hand.getAmount()) p.getInventory().setItemInMainHand(null);
        else {
            hand.setAmount(hand.getAmount() - n);
            p.getInventory().setItemInMainHand(hand);
        }
        Lot l = new Lot();
        l.id = nextId++;
        l.seller = p.getUniqueId();
        l.sellerName = p.getName();
        l.item = sold;
        l.donate = pr.donate;
        l.price = pr.v;
        l.expires = System.currentTimeMillis() + lotHours() * 3_600_000L;
        lots.put(l.id, l);
        dirty = true;
        p.sendMessage(T.m("&6[Аукцион] &aВыставлено: &f" + itemName(sold) + " &7×" + n + " &aза "
                + priceText(pr.donate, pr.v) + "&a на " + lotHours() + " ч."));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.5f);
        return null;
    }

    private long fee(long amount) {
        double pct = pl.getConfig().getDouble("auction.tax-percent", 0);
        if (pct <= 0) return 0;
        return (long) Math.floor(amount * pct / 100.0);
    }

    private void pay(UUID to, boolean donate, long amount) {
        if (donate) pl.eco().addDonate(to, amount);
        else pl.eco().addCoins(to, amount);
    }

    /** Покупка лота. */
    String buyLot(Player p, int id) {
        Lot l = lots.get(id);
        if (l == null) return "Этот лот уже куплен или снят с продажи.";
        if (l.seller.equals(p.getUniqueId())) return "Это твой лот. Снять его можно во вкладке «Мои».";
        boolean ok = l.donate ? pl.eco().takeDonate(p.getUniqueId(), l.price)
                : pl.eco().takeCoins(p.getUniqueId(), l.price);
        if (!ok) return "Недостаточно средств. Нужно: " + T.plain(priceText(l.donate, l.price));
        lots.remove(id);
        long net = l.price - fee(l.price);
        pay(l.seller, l.donate, net);
        giveOrStore(p, l.item.clone(), 0);
        dirty = true;
        String nm = itemName(l.item) + " ×" + l.item.getAmount();
        p.sendMessage(T.m("&6[Аукцион] &aКуплено: &f" + nm + " &aза " + priceText(l.donate, l.price)
                + "&a у игрока &f" + l.sellerName + "&a."));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        notify(l.seller, "&6[Аукцион] &aПродано: &f" + nm + " &aигроку &f" + p.getName() + " &aза "
                + priceText(l.donate, l.price) + "&a. Получено: " + priceText(l.donate, net) + "&a.");
        return null;
    }

    /** Снять свой лот с продажи. */
    String cancelLot(Player p, int id) {
        Lot l = lots.get(id);
        if (l == null) return "Лот не найден.";
        if (!l.seller.equals(p.getUniqueId()) && !KuzyaAuction.isAdmin(p)) return "Это не твой лот.";
        lots.remove(id);
        if (l.seller.equals(p.getUniqueId())) giveOrStore(p, l.item.clone(), System.currentTimeMillis() + storageHours() * 3_600_000L);
        else store(l.seller, l.item.clone(), System.currentTimeMillis() + storageHours() * 3_600_000L);
        dirty = true;
        p.sendMessage(T.m("&6[Аукцион] &eЛот снят с продажи: &f" + itemName(l.item)
                + "&e. Предмет у тебя в инвентаре (или в хранилище)."));
        return null;
    }

    /** Создать скупку из черновика. Деньги резервируются сразу. */
    String createOrder(Player p, Draft d) {
        if (d.mat == null) return "Предмет не выбран.";
        if (d.unit < 1) return "Укажи цену за 1 штуку.";
        if (d.qty < 1 || d.qty > maxOrderAmount()) return "Количество: от 1 до " + maxOrderAmount() + ".";
        if (countOrders(p.getUniqueId()) >= orderLimit(p)) {
            return "Лимит скупок достигнут: " + orderLimit(p) + ". Отмени старую или дождись выполнения.";
        }
        long total;
        try {
            total = Math.multiplyExact((long) d.qty, d.unit);
        } catch (ArithmeticException ex) {
            return "Слишком большая сумма.";
        }
        boolean ok = d.donate ? pl.eco().takeDonate(p.getUniqueId(), total) : pl.eco().takeCoins(p.getUniqueId(), total);
        if (!ok) return "Недостаточно средств. Нужно зарезервировать: " + T.plain(priceText(d.donate, total));
        Order o = new Order();
        o.id = nextId++;
        o.owner = p.getUniqueId();
        o.ownerName = p.getName();
        o.mat = d.mat;
        o.donate = d.donate;
        o.unit = d.unit;
        o.total = d.qty;
        orders.put(o.id, o);
        dirty = true;
        p.sendMessage(T.m("&6[Аукцион] &aСкупка создана: &f" + RuNames.name(d.mat) + " &7×" + d.qty
                + " &aпо " + priceText(d.donate, d.unit) + "&a за шт. Зарезервировано: "
                + priceText(d.donate, total) + "&a."));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.5f);
        return null;
    }

    /** Отменить свою скупку: остаток денег возвращается. */
    String cancelOrder(Player p, int id) {
        Order o = orders.get(id);
        if (o == null) return "Скупка не найдена.";
        if (!o.owner.equals(p.getUniqueId()) && !KuzyaAuction.isAdmin(p)) return "Это не твоя скупка.";
        orders.remove(id);
        long back = o.remaining() * o.unit;
        pay(o.owner, o.donate, back);
        dirty = true;
        p.sendMessage(T.m("&6[Аукцион] &eСкупка отменена: &f" + RuNames.name(o.mat)
                + "&e. Возвращено: " + priceText(o.donate, back) + "&e. Уже скупленное — в хранилище."));
        return null;
    }

    /** Продать предметы в чужую скупку. */
    String fillOrder(Player p, int id, boolean single) {
        Order o = orders.get(id);
        if (o == null) return "Эта скупка уже выполнена или отменена.";
        if (o.owner.equals(p.getUniqueId())) return "Это твоя скупка. Отменить её можно во вкладке «Мои».";
        ItemStack probe = new ItemStack(o.mat);
        int have = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && it.isSimilar(probe)) have += it.getAmount();
        }
        if (have <= 0) return "У тебя нет подходящих предметов: " + RuNames.name(o.mat)
                + " (без названия, чар и повреждений).";
        int n = Math.min(have, o.remaining());
        if (single) n = Math.min(n, 1);
        int left = n;
        ItemStack[] cont = p.getInventory().getStorageContents();
        for (int i = 0; i < cont.length && left > 0; i++) {
            ItemStack it = cont[i];
            if (it == null || !it.isSimilar(probe)) continue;
            int take = Math.min(left, it.getAmount());
            if (take >= it.getAmount()) cont[i] = null;
            else it.setAmount(it.getAmount() - take);
            left -= take;
        }
        p.getInventory().setStorageContents(cont);

        long gross = n * o.unit;
        long net = gross - fee(gross);
        pay(p.getUniqueId(), o.donate, net);
        o.filled += n;
        ItemStack got = new ItemStack(o.mat, n);
        store(o.owner, got, 0);
        boolean done = o.remaining() <= 0;
        if (done) orders.remove(o.id);
        dirty = true;

        String nm = RuNames.name(o.mat) + " ×" + n;
        p.sendMessage(T.m("&6[Аукцион] &aПродано: &f" + nm + " &aигроку &f" + o.ownerName + " &aза "
                + priceText(o.donate, gross) + "&a. Получено: " + priceText(o.donate, net) + "&a."));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        notify(o.owner, "&6[Аукцион] &aСкуплено: &f" + nm + " &aу игрока &f" + p.getName() + " &aпо "
                + priceText(o.donate, o.unit) + "&a за шт. (итого " + priceText(o.donate, gross)
                + "&a). Забери в хранилище." + (done ? " &eСкупка выполнена полностью!" : ""));
        return null;
    }

    // ---------- Хранилище ----------

    /** Положить в хранилище игрока (expires = 0 — без срока). Дробит на стаки и склеивает. */
    void store(UUID owner, ItemStack item, long expires) {
        List<Stored> list = storageOf(owner);
        int left = item.getAmount();
        int max = item.getMaxStackSize();
        if (expires == 0) {
            for (Stored s : list) {
                if (left <= 0) break;
                if (s.expires != 0 || !s.item.isSimilar(item)) continue;
                int room = max - s.item.getAmount();
                if (room <= 0) continue;
                int add = Math.min(room, left);
                s.item.setAmount(s.item.getAmount() + add);
                left -= add;
            }
        }
        while (left > 0) {
            int n = Math.min(max, left);
            ItemStack c = item.clone();
            c.setAmount(n);
            Stored s = new Stored();
            s.id = nextId++;
            s.owner = owner;
            s.item = c;
            s.expires = expires;
            list.add(s);
            left -= n;
        }
        dirty = true;
    }

    /** Отдать в инвентарь, что не влезло — в хранилище. */
    void giveOrStore(Player p, ItemStack item, long expires) {
        Map<Integer, ItemStack> over = p.getInventory().addItem(item);
        for (ItemStack it : over.values()) store(p.getUniqueId(), it, expires);
        if (!over.isEmpty()) p.sendMessage(T.m("&6[Аукцион] &eИнвентарь полон — часть предметов лежит в хранилище."));
    }

    /** Забрать из хранилища. */
    String take(Player p, int id) {
        List<Stored> list = storageOf(p.getUniqueId());
        Stored st = null;
        for (Stored s : list) if (s.id == id) st = s;
        if (st == null) return "Предмет уже забран или удалён.";
        Map<Integer, ItemStack> over = p.getInventory().addItem(st.item.clone());
        if (over.isEmpty()) {
            list.remove(st);
        } else {
            int left = 0;
            for (ItemStack it : over.values()) left += it.getAmount();
            if (left >= st.item.getAmount()) return "В инвентаре нет места.";
            st.item.setAmount(left);
        }
        dirty = true;
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1f);
        return null;
    }

    // ---------- Срок жизни ----------

    public void tick() {
        long now = System.currentTimeMillis();
        List<Lot> expired = new ArrayList<>();
        for (Lot l : lots.values()) if (l.expires <= now) expired.add(l);
        for (Lot l : expired) {
            lots.remove(l.id);
            store(l.seller, l.item.clone(), now + storageHours() * 3_600_000L);
            notify(l.seller, "&6[Аукцион] &eЛот не продан и снят: &f" + itemName(l.item) + " &7×" + l.item.getAmount()
                    + "&e. Он в хранилище — забери за " + storageHours() + " ч, иначе предмет удалится.");
        }
        for (Map.Entry<UUID, List<Stored>> e : storage.entrySet()) {
            Iterator<Stored> it = e.getValue().iterator();
            while (it.hasNext()) {
                Stored s = it.next();
                if (s.expires > 0 && s.expires <= now) {
                    it.remove();
                    dirty = true;
                    notify(e.getKey(), "&6[Аукцион] &cПредмет удалён из хранилища (не забрал вовремя): &f"
                            + itemName(s.item) + " &7×" + s.item.getAmount());
                }
            }
        }
        if (!expired.isEmpty()) dirty = true;
    }

    // ---------- Файл ----------

    private static String enc(ItemStack it) {
        return Base64.getEncoder().encodeToString(it.serializeAsBytes());
    }

    private static ItemStack dec(String s) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(s));
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        nextId = Math.max(1, y.getInt("next", 1));
        ConfigurationSection ls = y.getConfigurationSection("lots");
        if (ls != null) {
            for (String k : ls.getKeys(false)) {
                try {
                    Lot l = new Lot();
                    l.id = Integer.parseInt(k);
                    l.seller = UUID.fromString(ls.getString(k + ".seller"));
                    l.sellerName = ls.getString(k + ".name", "?");
                    l.item = dec(ls.getString(k + ".item"));
                    l.donate = ls.getBoolean(k + ".donate");
                    l.price = ls.getLong(k + ".price");
                    l.expires = ls.getLong(k + ".expires");
                    lots.put(l.id, l);
                } catch (Exception ex) {
                    pl.getLogger().warning("Битый лот аукциона " + k + ": " + ex.getMessage());
                }
            }
        }
        ConfigurationSection os = y.getConfigurationSection("orders");
        if (os != null) {
            for (String k : os.getKeys(false)) {
                try {
                    Order o = new Order();
                    o.id = Integer.parseInt(k);
                    o.owner = UUID.fromString(os.getString(k + ".owner"));
                    o.ownerName = os.getString(k + ".name", "?");
                    o.mat = Material.valueOf(os.getString(k + ".mat"));
                    o.donate = os.getBoolean(k + ".donate");
                    o.unit = os.getLong(k + ".unit");
                    o.total = os.getInt(k + ".total");
                    o.filled = os.getInt(k + ".filled");
                    orders.put(o.id, o);
                } catch (Exception ex) {
                    pl.getLogger().warning("Битая скупка аукциона " + k + ": " + ex.getMessage());
                }
            }
        }
        ConfigurationSection ss = y.getConfigurationSection("storage");
        if (ss != null) {
            for (String u : ss.getKeys(false)) {
                try {
                    UUID uid = UUID.fromString(u);
                    ConfigurationSection us = ss.getConfigurationSection(u);
                    if (us == null) continue;
                    for (String k : us.getKeys(false)) {
                        Stored s = new Stored();
                        s.id = Integer.parseInt(k);
                        s.owner = uid;
                        s.item = dec(us.getString(k + ".item"));
                        s.expires = us.getLong(k + ".expires");
                        storageOf(uid).add(s);
                    }
                } catch (Exception ex) {
                    pl.getLogger().warning("Битая запись хранилища " + u + ": " + ex.getMessage());
                }
            }
        }
        ConfigurationSection ns = y.getConfigurationSection("notes");
        if (ns != null) {
            for (String u : ns.getKeys(false)) {
                try {
                    notes.put(UUID.fromString(u), new ArrayList<>(ns.getStringList(u)));
                } catch (IllegalArgumentException ignored) {
                    // пропуск
                }
            }
        }
    }

    public void saveIfDirty() {
        if (dirty) save();
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("next", nextId);
        for (Lot l : lots.values()) {
            String p = "lots." + l.id;
            y.set(p + ".seller", l.seller.toString());
            y.set(p + ".name", l.sellerName);
            y.set(p + ".item", enc(l.item));
            y.set(p + ".donate", l.donate);
            y.set(p + ".price", l.price);
            y.set(p + ".expires", l.expires);
        }
        for (Order o : orders.values()) {
            String p = "orders." + o.id;
            y.set(p + ".owner", o.owner.toString());
            y.set(p + ".name", o.ownerName);
            y.set(p + ".mat", o.mat.name());
            y.set(p + ".donate", o.donate);
            y.set(p + ".unit", o.unit);
            y.set(p + ".total", o.total);
            y.set(p + ".filled", o.filled);
        }
        for (Map.Entry<UUID, List<Stored>> e : storage.entrySet()) {
            for (Stored s : e.getValue()) {
                String p = "storage." + e.getKey() + "." + s.id;
                y.set(p + ".item", enc(s.item));
                y.set(p + ".expires", s.expires);
            }
        }
        for (Map.Entry<UUID, List<String>> e : notes.entrySet()) {
            y.set("notes." + e.getKey(), e.getValue());
        }
        try {
            pl.getDataFolder().mkdirs();
            y.save(file);
            dirty = false;
        } catch (IOException ex) {
            pl.getLogger().severe("Не удалось сохранить auction.yml: " + ex.getMessage());
        }
    }
}
