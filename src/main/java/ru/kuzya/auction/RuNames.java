package ru.kuzya.auction;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;

/** Русские названия предметов (из ru_items.txt) и поиск по названию или ID. */
final class RuNames {
    private static final Map<Material, String> NAMES = new HashMap<>();
    private static final Map<Material, String> NORM = new HashMap<>();

    private RuNames() {}

    static void load(KuzyaAuction pl) {
        NAMES.clear();
        NORM.clear();
        try (InputStream in = pl.getResource("ru_items.txt")) {
            if (in == null) {
                pl.getLogger().warning("ru_items.txt не найден — поиск по русским названиям не работает.");
                return;
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                int i = line.indexOf('=');
                if (i < 1) continue;
                Material m = Material.matchMaterial(line.substring(0, i));
                if (m == null || m.isAir() || !m.isItem()) continue;
                String name = line.substring(i + 1).trim();
                NAMES.put(m, name);
                NORM.put(m, norm(name));
            }
        } catch (IOException ex) {
            pl.getLogger().warning("Не удалось прочитать ru_items.txt: " + ex.getMessage());
        }
        pl.getLogger().info("Русских названий предметов: " + NAMES.size());
    }

    static String name(Material m) {
        String n = NAMES.get(m);
        if (n != null) return n;
        String s = m.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String norm(String s) {
        String t = s.toLowerCase(Locale.ROOT).replace('ё', 'е');
        t = t.replaceAll("[^a-zа-я0-9]+", " ").trim();
        return t;
    }

    private static boolean has(String name, String tok) {
        if (name.contains(tok)) return true;
        if (tok.length() >= 5 && name.contains(tok.substring(0, tok.length() - 1))) return true;
        return tok.length() >= 6 && name.contains(tok.substring(0, tok.length() - 2));
    }

    /** Ищет по ID (diamond) или по названию («алмаз», «алмазная кирка»). До 45 результатов. */
    static List<Material> search(String raw, Set<Material> banned) {
        List<Material> out = new ArrayList<>();
        String q = norm(raw);
        if (q.isEmpty()) return out;

        Material byId = Material.matchMaterial(raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_'));
        if (byId != null && byId.isItem() && !byId.isAir() && !banned.contains(byId)) {
            out.add(byId);
            return out;
        }
        for (Map.Entry<Material, String> e : NORM.entrySet()) {
            if (e.getValue().equals(q) && !banned.contains(e.getKey())) out.add(e.getKey());
        }
        if (!out.isEmpty()) return out;

        String[] toks = q.split(" ");
        for (Map.Entry<Material, String> e : NORM.entrySet()) {
            Material m = e.getKey();
            if (banned.contains(m)) continue;
            String n = e.getValue();
            String id = m.name().toLowerCase(Locale.ROOT).replace('_', ' ');
            boolean ok = true;
            for (String t : toks) {
                if (!(has(n, t) || id.contains(t))) {
                    ok = false;
                    break;
                }
            }
            if (ok) out.add(m);
        }
        out.sort((a, b) -> {
            int c = Integer.compare(NAMES.get(a).length(), NAMES.get(b).length());
            return c != 0 ? c : NAMES.get(a).compareTo(NAMES.get(b));
        });
        if (out.size() > 45) return new ArrayList<>(out.subList(0, 45));
        return out;
    }
}
