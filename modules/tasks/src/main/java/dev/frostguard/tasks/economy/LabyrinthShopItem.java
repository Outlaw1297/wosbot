package dev.frostguard.tasks.economy;

import java.util.Locale;

import dev.frostguard.api.configs.TemplatesEnum;

/**
 * Weekly Labyrinth Shop purchases in priority order. Limits and prices were
 * read from the live shop on 2026-12-25; a different price is refused rather
 * than paid.
 */
enum LabyrinthShopItem {

    MITHRIL("Mithril", 1, 2_500, TemplatesEnum.LABYRINTH_SHOP_MITHRIL),
    REFINED_FIRE_CRYSTAL("Refined Fire Crystal", 3, 1_500, TemplatesEnum.LABYRINTH_SHOP_REFINED_FIRE_CRYSTAL),
    MYTHIC_GENERAL_HERO_SHARD("Mythic General Hero Shard", 5, 500,
            TemplatesEnum.LABYRINTH_SHOP_MYTHIC_GENERAL_SHARD);

    private static final int NAME_MISREAD_LETTERS = 2;

    private final String displayName;
    private final int weeklyLimit;
    private final int price;
    private final TemplatesEnum icon;

    LabyrinthShopItem(String displayName, int weeklyLimit, int price, TemplatesEnum icon) {
        this.displayName = displayName;
        this.weeklyLimit = weeklyLimit;
        this.price = price;
        this.icon = icon;
    }

    String displayName() {
        return displayName;
    }

    int weeklyLimit() {
        return weeklyLimit;
    }

    int price() {
        return price;
    }

    TemplatesEnum icon() {
        return icon;
    }

    /** Accepts the Buy dialog title with at most two misread letters. */
    boolean isNamed(String dialogTitle) {
        return distance(letters(displayName), letters(dialogTitle)) <= NAME_MISREAD_LETTERS;
    }

    private static String letters(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }

    private static int distance(String expected, String actual) {
        int[] previous = new int[actual.length() + 1];
        for (int column = 0; column < previous.length; column++) {
            previous[column] = column;
        }
        for (int row = 1; row <= expected.length(); row++) {
            int[] current = new int[previous.length];
            current[0] = row;
            for (int column = 1; column < current.length; column++) {
                int substitution = previous[column - 1]
                        + (expected.charAt(row - 1) == actual.charAt(column - 1) ? 0 : 1);
                current[column] = Math.min(substitution,
                        1 + Math.min(previous[column], current[column - 1]));
            }
            previous = current;
        }
        return previous[actual.length()];
    }
}
