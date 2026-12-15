package dev.frostguard.engine.helper;

import java.util.Locale;

/**
 * Detects the English Tips dialog:
 * "The account has been logged in on another device. Please sign in again on this device."
 * Contact Us / Reconnect are supporting evidence only.
 */
public final class LoggedInElsewhereClassifier {

    private LoggedInElsewhereClassifier() {
    }

    public static boolean matchesBody(String bodyText) {
        String normalized = normalize(bodyText);
        if (normalized.isEmpty()) {
            return false;
        }
        boolean loggedElsewhere = (normalized.contains("loggedin") || normalized.contains("logged"))
                && normalized.contains("anotherdevice");
        boolean signInAgain = normalized.contains("signinagain")
                || (normalized.contains("signin") && normalized.contains("thisdevice"));
        return loggedElsewhere || (normalized.contains("anotherdevice") && signInAgain);
    }

    public static boolean matchesTipsTitle(String titleText) {
        return normalize(titleText).equals("tips") || normalize(titleText).contains("tips");
    }

    /** True when body OCR alone proves the conflict dialog. */
    public static boolean matches(String titleText, String bodyText) {
        if (!matchesBody(bodyText)) {
            return false;
        }
        // Title is optional; Tips is usual but OCR can miss the small header.
        return true;
    }

    public static boolean matchesContactUsButtons(String buttonBandText) {
        String normalized = normalize(buttonBandText);
        return normalized.contains("contactus") || normalized.contains("contact");
    }

    public static String normalize(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
