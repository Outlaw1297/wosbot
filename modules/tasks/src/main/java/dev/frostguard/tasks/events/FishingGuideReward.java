package dev.frostguard.tasks.events;

/** A first-time catch covers fishing with one Guide card. Another catch shows another card. */
final class FishingGuideReward {
    static final int MAX_CARDS = 8;

    private FishingGuideReward() { }

    static boolean present(String heading, String hint) {
        String title = letters(heading);
        String line = letters(hint);
        boolean guide = title.contains("guide") || title.contains("gulde");
        boolean earned = title.contains("congrat") || title.contains("earning") || title.contains("new");
        boolean continueHint = line.contains("continue") || line.contains("anywhere");
        return guide && (earned || continueHint);
    }

    private static String letters(String text) {
        if (text == null) return "";
        StringBuilder letters = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char character = Character.toLowerCase(text.charAt(i));
            if (character >= 'a' && character <= 'z') letters.append(character);
        }
        return letters.toString();
    }
}
