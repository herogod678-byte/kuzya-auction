package ru.kuzya.auction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Меню аукциона: главное меню (выбор), раздел «Продажа», раздел «Скупка», хранилище. */
public final class AuctionGui implements Listener {
    private static final int PAGE = 36;
    private final KuzyaAuction pl;
    private final Auction au;
    private final Map<UUID, Map<Integer, String>> slotMap = new HashMap<>();
    private final Map<UUID, List<Material>> picks = new HashMap<>();

    public AuctionGui(KuzyaAuction pl, Auction au) {
        this.pl = pl;
        this.au = au;
        au.setGui(this);
    }

    // ---------- Вспомогательное ----------

    private void click(Player p) {
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    private void no(Player p) {
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
    }

    private ItemStack icon(Material m, String name, boolean glow, String... lore) {
        ItemStack it = Items.simple(m, name, lore);
        if (glow) {
            ItemMeta mt = it.getItemMeta();
            mt.setEnchantmentGlintOverride(true);
            it.setItemMeta(mt);
        }
        return it;
    }

    private ItemStack iconLines(Material m, String name, boolean glow, List<String> lore) {
        return icon(m, name, glow, lore.toArray(new String[0]));
    }

    private boolean guard(Player p) {
        if (au.canUse(p)) return true;
        p.closeInventory();
        p.sendMessage(T.m(Auction.NEED_NPC));
        no(p);
        return false;
    }

    private static boolean saleTab(String t) { return t.equals("lots") || t.equals("mylots"); }
    private static boolean buyTab(String t) { return t.equals("orders") || t.equals("myorders"); }

    private static Material paneFor(String tab) {
        if (saleTab(tab)) return Material.ORANGE_STAINED_GLASS_PANE;
        if (buyTab(tab)) return Material.LIME_STAINED_GLASS_PANE;
        return Material.PURPLE_STAINED_GLASS_PANE;
    }

    private int countMyLots(UUID id) {
        int n = 0;
        for (Auction.Lot l : au.lots().values()) if (l.seller.equals(id)) n++;
        return n;
    }

    private int countMyOrders(UUID id) {
        int n = 0;
        for (Auction.Order o : au.orders().values()) if (o.owner.equals(id)) n++;
        return n;
    }

    private ItemStack balanceIcon(Player p) {
        UUID me = p.getUniqueId();
        return Items.simple(Material.GOLD_INGOT, "&6Твой баланс",
                "&7Коины: " + pl.eco().coinsText(pl.eco().coins(me)),
                "&7Донат: " + pl.eco().donateText(pl.eco().donate(me)));
    }

    // ---------- Главное меню: выбор ----------

    public void open(Player p) {
        GuiHolder h = new GuiHolder("ah_hub", "");
        Inventory inv = Bukkit.createInventory(h, 36, T.m("&8Аукцион"));
        h.setInventory(inv);
        renderHub(p, inv);
        p.openInventory(inv);
    }

    private void renderHub(Player p, Inventory inv) {
        UUID me = p.getUniqueId();
        for (int i = 0; i < 36; i++) inv.setItem(i, Items.pane(Material.GRAY_STAINED_GLASS_PANE));
        for (int i = 0; i < 9; i++) inv.setItem(i, Items.pane(Material.CYAN_STAINED_GLASS_PANE));
        for (int i = 27; i < 36; i++) inv.setItem(i, Items.pane(Material.CYAN_STAINED_GLASS_PANE));

        inv.setItem(11, icon(Material.CHEST, "&6&lПРОДАЖА", false,
                "&7Здесь продают предметы за коины.", "",
                "&7• смотри, что выставили другие игроки",
                "&7• выставляй свои предметы на продажу", "",
                "&7Лотов на продаже: &f" + au.lots().size(),
                "", "&eКлик — открыть"));
        inv.setItem(15, icon(Material.EMERALD, "&a&lСКУПКА", false,
                "&7Здесь покупают нужные ресурсы.", "",
                "&7• продай свои предметы тем, кто их ищет",
                "&7• закажи ресурс сам: коины или $", "",
                "&7Заявок на скупку: &f" + au.orders().size(),
                "", "&eКлик — открыть"));
        inv.setItem(13, icon(Material.BOOK, "&e&lКак это работает", false,
                "&6Продажа &7— ты ставишь цену в коинах за весь",
                "&7лот. Лот висит &f" + au.lotHours() + " ч&7, потом уходит в хранилище.", "",
                "&aСкупка &7— ты просишь предмет и платишь за",
                "&7каждую штуку (коины или $). Деньги резервируются,",
                "&7купленное падает в хранилище.", "",
                "&dХранилище &7— сюда приходит всё купленное и",
                "&7непроданное. Непроданное хранится &f" + au.storageHours() + " ч&7.", "",
                "&7Лимиты: лотов &f" + au.lotLimit(p) + "&7, скупок &f" + au.orderLimit(p),
                au.canRemote(p) ? "&7Удалённо: &f/ah &8(привилегия)" : "&8Пользоваться можно рядом с аукционистом"));

        inv.setItem(28, icon(Material.WRITABLE_BOOK, "&6Мои лоты", false,
                "&7Выставлено: &f" + countMyLots(me) + "&7/" + au.lotLimit(p), "", "&eКлик — открыть"));
        inv.setItem(30, icon(Material.PAPER, "&aМои скупки", false,
                "&7Заявок: &f" + countMyOrders(me) + "&7/" + au.orderLimit(p), "", "&eКлик — открыть"));
        inv.setItem(32, icon(Material.ENDER_CHEST, "&dХранилище", false,
                "&7Предметов: &f" + au.storageOf(me).size(), "&7Купленное и непроданное", "", "&eКлик — открыть"));
        inv.setItem(34, balanceIcon(p));
    }

    // ---------- Разделы: список ----------

    public void openMain(Player p, String tab, int page) {
        GuiHolder h = new GuiHolder("ah_main", tab + ":" + page);
        String title = saleTab(tab) ? "&8Аукцион › &6Продажа" : buyTab(tab) ? "&8Аукцион › &aСкупка" : "&8Аукцион › &dХранилище";
        Inventory inv = Bukkit.createInventory(h, 54, T.m(title));
        h.setInventory(inv);
        render(p, inv, tab, page);
        p.openInventory(inv);
    }

    private void render(Player p, Inventory inv, String tab, int page) {
        UUID me = p.getUniqueId();
        long now = System.currentTimeMillis();
        for (int i = 0; i < 54; i++) inv.setItem(i, null);
        Material pane = paneFor(tab);
        for (int i = 0; i < 9; i++) inv.setItem(i, Items.pane(pane));
        for (int i = 45; i < 54; i++) inv.setItem(i, Items.pane(pane));

        List<ItemStack> disp = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        String empty;
        switch (tab) {
            case "lots": {
                List<Auction.Lot> l = new ArrayList<>(au.lots().values());
                l.sort((a, b) -> Integer.compare(b.id, a.id));
                for (Auction.Lot x : l) {
                    List<String> lore = new ArrayList<>();
                    lore.add("");
                    lore.add("&7Продавец: &f" + x.sellerName);
                    lore.add("&7Цена: " + au.priceText(x.donate, x.price));
                    lore.add("&7Осталось: &f" + Auction.timeLeft(x.expires - now));
                    lore.add("");
                    lore.add(x.seller.equals(me) ? "&8Твой лот — снять во вкладке «Мои лоты»"
                            : x.donate ? "&eКлик — купить (с подтверждением)" : "&eКлик — купить");
                    disp.add(Items.withLore(x.item, lore));
                    keys.add("lot:" + x.id);
                }
                empty = "&7Лотов пока нет. Выставь первый!";
                break;
            }
            case "mylots": {
                for (Auction.Lot x : au.lots().values()) {
                    if (!x.seller.equals(me)) continue;
                    List<String> lore = new ArrayList<>();
                    lore.add("");
                    lore.add("&7Цена: " + au.priceText(x.donate, x.price));
                    lore.add("&7Осталось: &f" + Auction.timeLeft(x.expires - now));
                    lore.add("");
                    lore.add("&eКлик — снять с продажи");
                    disp.add(Items.withLore(x.item, lore));
                    keys.add("mylot:" + x.id);
                }
                empty = "&7У тебя нет лотов на продаже.";
                break;
            }
            case "orders": {
                List<Auction.Order> l = new ArrayList<>(au.orders().values());
                l.sort((a, b) -> Integer.compare(b.id, a.id));
                for (Auction.Order o : l) {
                    disp.add(orderIcon(p, o, false));
                    keys.add("order:" + o.id);
                }
                empty = "&7Заявок на скупку пока нет.";
                break;
            }
            case "myorders": {
                for (Auction.Order o : au.orders().values()) {
                    if (!o.owner.equals(me)) continue;
                    disp.add(orderIcon(p, o, true));
                    keys.add("myorder:" + o.id);
                }
                empty = "&7У тебя нет заявок на скупку.";
                break;
            }
            default: {
                for (Auction.Stored s : au.storageOf(me)) {
                    List<String> lore = new ArrayList<>();
                    lore.add("");
                    if (s.expires > 0) lore.add("&cУдалится через: &f" + Auction.timeLeft(s.expires - now));
                    else lore.add("&7Хранится без срока");
                    lore.add("&eКлик — забрать");
                    disp.add(Items.withLore(s.item, lore));
                    keys.add("stored:" + s.id);
                }
                empty = "&7Хранилище пусто.";
                break;
            }
        }

        int pages = Math.max(1, (disp.size() + PAGE - 1) / PAGE);
        int pg = Math.max(0, Math.min(page, pages - 1));
        Map<Integer, String> map = new HashMap<>();
        for (int i = 0; i < PAGE; i++) {
            int idx = pg * PAGE + i;
            if (idx >= disp.size()) break;
            inv.setItem(9 + i, disp.get(idx));
            map.put(9 + i, keys.get(idx));
        }
        slotMap.put(me, map);
        if (disp.isEmpty()) inv.setItem(22, Items.simple(Material.BARRIER, empty));

        // верхняя строка
        inv.setItem(0, Items.simple(Material.ARROW, "&7« В меню аукциона"));
        if (saleTab(tab)) {
            inv.setItem(3, icon(Material.CHEST, "&6Все лоты", tab.equals("lots"), "&7Что продают игроки", "&7Всего: &f" + au.lots().size()));
            inv.setItem(5, icon(Material.WRITABLE_BOOK, "&6Мои лоты", tab.equals("mylots"),
                    "&7Выставлено: &f" + countMyLots(me) + "&7/" + au.lotLimit(p)));
            inv.setItem(8, Items.simple(Material.OAK_SIGN, "&eКак продать",
                    "&7Возьми предмет в руку и нажми", "&6«Выставить предмет»&7 внизу,", "&7либо напиши &f/ah sell ЦЕНА",
                    "&7Цена — за весь лот, &fтолько в коинах&7.", "&7Лот висит &f" + au.lotHours() + " ч&7."));
        } else if (buyTab(tab)) {
            inv.setItem(3, icon(Material.EMERALD, "&aВсе заявки", tab.equals("orders"),
                    "&7Что хотят купить игроки", "&7Всего: &f" + au.orders().size()));
            inv.setItem(5, icon(Material.PAPER, "&aМои скупки", tab.equals("myorders"),
                    "&7Заявок: &f" + countMyOrders(me) + "&7/" + au.orderLimit(p)));
            inv.setItem(8, Items.simple(Material.OAK_SIGN, "&eКак это работает",
                    "&aЛКМ &7по заявке — продать всё, что есть,", "&aПКМ &7— продать 1 шт.",
                    "&7Своя скупка: &f«Создать скупку»&7 внизу.", "&7Валюта: коины или &a$&7 (от 0.01)."));
        } else {
            inv.setItem(4, Items.simple(Material.ENDER_CHEST, "&dХранилище",
                    "&7Сюда приходят купленные предметы", "&7и непроданные лоты.",
                    "&7Непроданное удалится через &f" + au.storageHours() + " ч&7."));
        }

        // нижняя строка
        inv.setItem(45, pg > 0 ? Items.simple(Material.ARROW, "&7« Назад (стр. " + pg + ")") : Items.pane(pane));
        if (saleTab(tab)) {
            inv.setItem(47, Items.simple(Material.ANVIL, "&6Выставить предмет из руки",
                    "&7Возьми предмет в руку и нажми.", "&7Цену введёшь в чат, например &f500&7.", "&7Продажа — только за коины.",
                    "", "&eКлик — выставить"));
        } else if (buyTab(tab)) {
            inv.setItem(47, Items.simple(Material.BOOK, "&aСоздать скупку",
                    "&7Напиши в чат название предмета,", "&7выбери количество, цену и валюту.",
                    "&7Деньги резервируются сразу.", "", "&eКлик — создать"));
        }
        inv.setItem(49, balanceIcon(p));
        if (!tab.equals("storage")) {
            inv.setItem(51, icon(Material.ENDER_CHEST, "&dХранилище", false,
                    "&7Предметов: &f" + au.storageOf(me).size(), "", "&eКлик — открыть"));
        }
        inv.setItem(53, pg < pages - 1 ? Items.simple(Material.ARROW, "&7Вперёд (стр. " + (pg + 2) + ") »") : Items.pane(pane));
    }

    private ItemStack orderIcon(Player p, Auction.Order o, boolean mine) {
        ItemStack it = new ItemStack(o.mat);
        ItemMeta mt = it.getItemMeta();
        List<Component> lore = new ArrayList<>();
        mt.displayName(T.c("&f" + RuNames.name(o.mat)));
        lore.add(T.c(""));
        lore.add(T.c("&7Покупает: &f" + o.ownerName));
        lore.add(T.c("&7Нужно ещё: &f" + o.remaining() + "&7 из " + o.total));
        lore.add(T.c("&7Цена за 1 шт.: " + au.priceText(o.donate, o.unit)));
        lore.add(T.c("&7Заплатят за остаток: " + au.priceText(o.donate, o.remaining() * o.unit)));
        lore.add(T.c(""));
        if (mine) {
            lore.add(T.c("&eКлик — отменить скупку"));
            lore.add(T.c("&7Вернётся: " + au.priceText(o.donate, o.remaining() * o.unit)));
        } else if (o.owner.equals(p.getUniqueId())) {
            lore.add(T.c("&8Твоя скупка — управление во вкладке «Мои скупки»"));
        } else {
            int have = 0;
            ItemStack probe = new ItemStack(o.mat);
            for (ItemStack x : p.getInventory().getStorageContents()) {
                if (x != null && x.isSimilar(probe)) have += x.getAmount();
            }
            lore.add(T.c("&7У тебя таких: &f" + have));
            lore.add(T.c("&eЛКМ — продать всё"));
            lore.add(T.c("&eПКМ — продать 1 шт."));
        }
        mt.lore(lore);
        it.setItemMeta(mt);
        return it;
    }

    // ---------- Подтверждение покупки (старые лоты за $) ----------

    private void openConfirm(Player p, Auction.Lot l) {
        GuiHolder h = new GuiHolder("ah_confirm", String.valueOf(l.id));
        Inventory inv = Bukkit.createInventory(h, 27, T.m("&8Подтверждение покупки"));
        h.setInventory(inv);
        for (int i = 0; i < 27; i++) inv.setItem(i, Items.pane(Material.ORANGE_STAINED_GLASS_PANE));
        inv.setItem(11, Items.simple(Material.LIME_WOOL, "&aКупить",
                "&7Цена: " + au.priceText(l.donate, l.price), "", "&eКлик — подтвердить"));
        inv.setItem(13, Items.withLore(l.item, List.of("", "&7Продавец: &f" + l.sellerName,
                "&7Цена: " + au.priceText(l.donate, l.price))));
        inv.setItem(15, Items.simple(Material.RED_WOOL, "&cОтмена"));
        p.openInventory(inv);
    }

    // ---------- Выбор предмета для скупки ----------

    private void openPick(Player p, List<Material> list) {
        picks.put(p.getUniqueId(), list);
        GuiHolder h = new GuiHolder("ah_pick", "");
        Inventory inv = Bukkit.createInventory(h, 54, T.m("&8Скупка › &aВыбери предмет"));
        h.setInventory(inv);
        for (int i = 45; i < 54; i++) inv.setItem(i, Items.pane(Material.LIME_STAINED_GLASS_PANE));
        for (int i = 0; i < list.size() && i < 45; i++) {
            Material m = list.get(i);
            inv.setItem(i, Items.simple(m, "&f" + RuNames.name(m), "&8" + m.name().toLowerCase(), "", "&eКлик — выбрать"));
        }
        inv.setItem(48, Items.simple(Material.ARROW, "&7« Искать заново"));
        inv.setItem(50, Items.simple(Material.BARRIER, "&cОтмена"));
        p.openInventory(inv);
    }

    // ---------- Настройка скупки ----------

    public void openDraft(Player p) {
        Auction.Draft d = au.drafts().get(p.getUniqueId());
        if (d == null || d.mat == null) {
            openMain(p, "orders", 0);
            return;
        }
        GuiHolder h = new GuiHolder("ah_draft", "");
        Inventory inv = Bukkit.createInventory(h, 27, T.m("&8Скупка › &aНастройка"));
        h.setInventory(inv);
        renderDraft(p, inv, d);
        p.openInventory(inv);
    }

    private void renderDraft(Player p, Inventory inv, Auction.Draft d) {
        for (int i = 0; i < 27; i++) inv.setItem(i, Items.pane(Material.LIME_STAINED_GLASS_PANE));
        inv.setItem(4, Items.simple(d.mat, "&f" + RuNames.name(d.mat), "&7Этот предмет ты будешь скупать"));
        inv.setItem(10, Items.simple(Material.PAPER, "&eКоличество: &f" + d.qty,
                "&7Сколько штук купить (до " + au.maxOrderAmount() + ")", "", "&eКлик — ввести в чат"));
        inv.setItem(12, Items.simple(Material.GOLD_NUGGET, "&eЦена за 1 шт.: "
                + (d.unit > 0 ? au.priceText(d.donate, d.unit) : "&cне задана"),
                "&7Коины — целое число, доллары — от 0.01", "", "&eКлик — ввести в чат"));
        inv.setItem(14, Items.simple(d.donate ? Material.EMERALD : Material.GOLD_INGOT,
                "&eВалюта: " + (d.donate ? "&aдоллары ($)" : "&6коины"),
                "&7Клик — переключить", "&8При смене цена сбрасывается"));
        long total = d.unit > 0 ? d.qty * d.unit : 0;
        long bal = d.donate ? pl.eco().donate(p.getUniqueId()) : pl.eco().coins(p.getUniqueId());
        inv.setItem(16, Items.simple(Material.CHEST, "&eИтого к резерву: " + (d.unit > 0 ? au.priceText(d.donate, total) : "&7—"),
                "&7Деньги резервируются сразу,", "&7при отмене вернутся.", "&7Твой баланс: " + au.priceText(d.donate, bal)));
        inv.setItem(18, Items.simple(Material.RED_WOOL, "&cОтмена"));
        inv.setItem(22, Items.simple(Material.LIME_WOOL, "&aСоздать скупку", "&7Подтвердить и зарезервировать деньги"));
    }

    // ---------- Ввод в чат ----------

    private void ask(Player p, String type, String text) {
        p.closeInventory();
        au.prompts().put(p.getUniqueId(), new Auction.Prompt(type));
        p.sendMessage(T.m(text));
        p.sendMessage(T.m("&7Напиши &fотмена&7, чтобы выйти."));
    }

    public void handlePrompt(Player p, Auction.Prompt pr, String text) {
        UUID id = p.getUniqueId();
        String low = text.toLowerCase();
        if (low.equals("отмена") || low.equals("cancel") || low.equals("-")) {
            au.prompts().remove(id);
            p.sendMessage(T.m("&7Отменено."));
            if (pr.type.equals("qty") || pr.type.equals("price")) openDraft(p);
            else if (pr.type.equals("sell")) openMain(p, "lots", 0);
            else openMain(p, "orders", 0);
            return;
        }
        if (!au.canUse(p)) {
            au.prompts().remove(id);
            p.sendMessage(T.m(Auction.NEED_NPC));
            return;
        }
        switch (pr.type) {
            case "sell": {
                String[] t = text.split("\\s+");
                Auction.Price price = au.parsePrice(t[0], false, true);
                if (price.err != null) {
                    p.sendMessage(T.m("&c" + price.err));
                    return;
                }
                int amount = 0;
                if (t.length > 1) {
                    try {
                        amount = Integer.parseInt(t[1]);
                    } catch (NumberFormatException ex) {
                        p.sendMessage(T.m("&cКоличество — целое число. Пример: 500 16"));
                        return;
                    }
                }
                au.prompts().remove(id);
                String err = au.sell(p, price, amount);
                if (err != null) {
                    p.sendMessage(T.m("&c" + err));
                    no(p);
                }
                openMain(p, "mylots", 0);
                break;
            }
            case "search": {
                List<Material> res = RuNames.search(text, au.banned());
                if (res.isEmpty()) {
                    p.sendMessage(T.m("&cНичего не найдено по запросу «" + text
                            + "». Попробуй иначе (например: алмаз, кирка, или ID: diamond)."));
                    return;
                }
                au.prompts().remove(id);
                if (res.size() == 1) {
                    Auction.Draft d = new Auction.Draft();
                    d.mat = res.get(0);
                    au.drafts().put(id, d);
                    openDraft(p);
                } else {
                    openPick(p, res);
                }
                break;
            }
            case "qty": {
                Auction.Draft d = au.drafts().get(id);
                if (d == null) {
                    au.prompts().remove(id);
                    return;
                }
                int n;
                try {
                    n = Integer.parseInt(text.replaceAll("[^0-9]", ""));
                } catch (NumberFormatException ex) {
                    p.sendMessage(T.m("&cВведи целое число."));
                    return;
                }
                if (n < 1 || n > au.maxOrderAmount()) {
                    p.sendMessage(T.m("&cКоличество: от 1 до " + au.maxOrderAmount() + "."));
                    return;
                }
                d.qty = n;
                au.prompts().remove(id);
                openDraft(p);
                break;
            }
            case "price": {
                Auction.Draft d = au.drafts().get(id);
                if (d == null) {
                    au.prompts().remove(id);
                    return;
                }
                Auction.Price price = au.parsePrice(text, d.donate);
                if (price.err != null) {
                    p.sendMessage(T.m("&c" + price.err));
                    return;
                }
                d.donate = price.donate;
                d.unit = price.v;
                au.prompts().remove(id);
                openDraft(p);
                break;
            }
            default:
                au.prompts().remove(id);
                break;
        }
    }

    // ---------- Клики ----------

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof GuiHolder h && h.type.startsWith("ah_")) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof GuiHolder h) || !h.type.startsWith("ah_")) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != top) return;
        int s = e.getRawSlot();
        if (!guard(p)) return;

        switch (h.type) {
            case "ah_hub":
                clickHub(p, s);
                break;
            case "ah_main":
                clickMain(p, e, top, h, s);
                break;
            case "ah_confirm": {
                int lotId = Integer.parseInt(h.data);
                if (s == 11) {
                    String err = au.buyLot(p, lotId);
                    if (err != null) {
                        p.sendMessage(T.m("&c" + err));
                        no(p);
                    }
                    openMain(p, "lots", 0);
                } else if (s == 15) {
                    click(p);
                    openMain(p, "lots", 0);
                }
                break;
            }
            case "ah_pick": {
                List<Material> list = picks.get(p.getUniqueId());
                if (s == 48) {
                    click(p);
                    ask(p, "search", "&6[Аукцион] &fНапиши название предмета по-русски (например &eалмаз&f) или ID (&ediamond&f).");
                    return;
                }
                if (s == 50) {
                    click(p);
                    openMain(p, "orders", 0);
                    return;
                }
                if (list == null || s < 0 || s >= list.size() || s >= 45) return;
                Auction.Draft d = new Auction.Draft();
                d.mat = list.get(s);
                au.drafts().put(p.getUniqueId(), d);
                click(p);
                openDraft(p);
                break;
            }
            case "ah_draft":
                clickDraft(p, top, s);
                break;
            default:
                break;
        }
    }

    private void clickHub(Player p, int s) {
        switch (s) {
            case 11: click(p); openMain(p, "lots", 0); break;
            case 15: click(p); openMain(p, "orders", 0); break;
            case 28: click(p); openMain(p, "mylots", 0); break;
            case 30: click(p); openMain(p, "myorders", 0); break;
            case 32: click(p); openMain(p, "storage", 0); break;
            default: break;
        }
    }

    private void clickMain(Player p, InventoryClickEvent e, Inventory top, GuiHolder h, int s) {
        String[] d = h.data.split(":");
        String tab = d[0];
        int page = Integer.parseInt(d[1]);
        boolean sale = saleTab(tab);
        boolean buy = buyTab(tab);
        if (s == 0) {
            click(p);
            open(p);
            return;
        }
        if (s == 3 && !tab.equals("storage")) {
            click(p);
            openMain(p, sale ? "lots" : "orders", 0);
            return;
        }
        if (s == 5 && !tab.equals("storage")) {
            click(p);
            openMain(p, sale ? "mylots" : "myorders", 0);
            return;
        }
        if (s == 45) {
            click(p);
            openMain(p, tab, Math.max(0, page - 1));
            return;
        }
        if (s == 53) {
            click(p);
            openMain(p, tab, page + 1);
            return;
        }
        if (s == 51 && !tab.equals("storage")) {
            click(p);
            openMain(p, "storage", 0);
            return;
        }
        if (s == 47 && sale) {
            click(p);
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) {
                p.sendMessage(T.m("&cСначала возьми предмет в руку."));
                no(p);
                return;
            }
            ask(p, "sell", "&6[Аукцион] &fВведи цену за лот в коинах, например &e500&f. "
                    + "Можно добавить количество: &e500 16&f. Сейчас в руке: &e" + au.itemName(hand) + " ×" + hand.getAmount());
            return;
        }
        if (s == 47 && buy) {
            click(p);
            ask(p, "search", "&6[Аукцион] &fНапиши название предмета, который хочешь скупать, по-русски "
                    + "(например &eалмаз&f) или ID (&ediamond&f).");
            return;
        }
        Map<Integer, String> map = slotMap.get(p.getUniqueId());
        String key = map == null ? null : map.get(s);
        if (key == null) return;
        String kind = key.substring(0, key.indexOf(':'));
        int id = Integer.parseInt(key.substring(key.indexOf(':') + 1));
        String err = null;
        switch (kind) {
            case "lot": {
                Auction.Lot l = au.lots().get(id);
                if (l == null) {
                    err = "Этот лот уже куплен или снят.";
                } else if (l.seller.equals(p.getUniqueId())) {
                    err = "Это твой лот. Снять его можно во вкладке «Мои лоты».";
                } else if (l.donate) {
                    click(p);
                    openConfirm(p, l);
                    return;
                } else {
                    err = au.buyLot(p, id);
                }
                break;
            }
            case "order":
                err = au.fillOrder(p, id, e.isRightClick());
                break;
            case "mylot":
                err = au.cancelLot(p, id);
                break;
            case "myorder":
                err = au.cancelOrder(p, id);
                break;
            case "stored":
                err = au.take(p, id);
                break;
            default:
                break;
        }
        if (err != null) {
            p.sendMessage(T.m("&c" + err));
            no(p);
        }
        render(p, top, tab, page);
    }

    private void clickDraft(Player p, Inventory top, int s) {
        Auction.Draft d = au.drafts().get(p.getUniqueId());
        if (d == null) {
            p.closeInventory();
            return;
        }
        switch (s) {
            case 10:
                click(p);
                ask(p, "qty", "&6[Аукцион] &fСколько штук купить? Введи число (до " + au.maxOrderAmount() + ").");
                break;
            case 12:
                click(p);
                ask(p, "price", "&6[Аукцион] &fЦена за 1 штуку: &e15 &f(коины) или &e0.25$ &f(доллары, от 0.01).");
                break;
            case 14:
                click(p);
                d.donate = !d.donate;
                d.unit = 0;
                renderDraft(p, top, d);
                break;
            case 18:
                click(p);
                au.drafts().remove(p.getUniqueId());
                openMain(p, "orders", 0);
                break;
            case 22: {
                String err = au.createOrder(p, d);
                if (err != null) {
                    p.sendMessage(T.m("&c" + err));
                    no(p);
                    return;
                }
                au.drafts().remove(p.getUniqueId());
                openMain(p, "myorders", 0);
                break;
            }
            default:
                break;
        }
    }
}
