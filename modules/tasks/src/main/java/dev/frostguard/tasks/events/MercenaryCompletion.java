package dev.frostguard.tasks.events;

import java.util.Locale;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;

/**
 * The "Challenge at Difficulty ... completed" text that replaces the hunt controls once the
 * last mercenary level is beaten. The block is read whole because the line break moves with
 * the length of the difficulty name.
 */
final class MercenaryCompletion {

    static final AreaData AREA = AreaData.of(330, 1040, 665, 1125);
    static final OcrSettingsData TEXT = OcrSettingsData.builder()
            .textLayout(OcrSettingsData.TextLayout.TEXT_BLOCK)
            .build();

    private MercenaryCompletion() {
    }

    static boolean isCompleted(String text) {
        if (text == null) {
            return false;
        }
        String letters = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return letters.contains("difficulty") && letters.contains("completed");
    }
}
