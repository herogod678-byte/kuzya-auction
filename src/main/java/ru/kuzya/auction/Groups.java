package ru.kuzya.auction;

import org.bukkit.entity.Player;

/** Группа игрока по тем же правам, что у KuzyaRegions и KuzyaShop. */
final class Groups {
    private Groups() {}

    static String of(Player p) {
        if (p.hasPermission("region.tier.kuzya")) return "kuzya";
        if (p.hasPermission("region.tier.premium")) return "premium";
        if (p.hasPermission("region.tier.vip")) return "vip";
        return "default";
    }

    static String title(KuzyaAuction pl, String g) {
        return switch (g) {
            case "kuzya" -> "КУЗЯ";
            case "premium" -> "Premium";
            case "vip" -> "VIP";
            default -> "Игрок";
        };
    }
}
