package dev.frostguard.tasks.events;

import java.util.Locale;

enum JourneyOfLightEventStatus {
    ACTIVE,
    ENDED,
    UNKNOWN;

    static JourneyOfLightEventStatus classify(String statusText, String queueText) {
        String normalizedStatus = lettersOnly(statusText);
        String normalizedQueues = lettersOnly(queueText);
        if (normalizedStatus.contains("collect") || normalizedQueues.contains("collect")) {
            return ENDED;
        }

        // Dia 2026-12-13 event-status: title OCR is clear; queue OCR of
        // "Employ Expedition Teams" / "Dispatch All" was rejected when either
        // token was missing or spaced oddly.
        boolean eventTitleVisible = normalizedStatus.contains("journeyoflight")
                || (normalizedStatus.contains("journey") && normalizedStatus.contains("light"));
        boolean queueControlsVisible = (normalizedQueues.contains("employ")
                && normalizedQueues.contains("expedition"))
                || normalizedQueues.contains("employexpedition")
                || normalizedQueues.contains("dispatchall")
                || normalizedQueues.contains("completeall")
                || normalizedQueues.contains("claimall")
                || normalizedQueues.contains("claim");
        if (eventTitleVisible && queueControlsVisible) {
            return ACTIVE;
        }
        return UNKNOWN;
    }

    private static String lettersOnly(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }
}
