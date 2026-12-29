package ru.kuzya.auction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/** Текст с цветами через &. */
final class T {
    private static final LegacyComponentSerializer L = LegacyComponentSerializer.legacyAmpersand();

    private T() {}

    static Component m(String s) {
        return L.deserialize(s);
    }

    /** Для предметов: без курсива. */
    static Component c(String s) {
        return L.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    static String plain(String s) {
        return s == null ? "" : s.replaceAll("(?i)&[0-9a-fk-or]", "");
    }
}
