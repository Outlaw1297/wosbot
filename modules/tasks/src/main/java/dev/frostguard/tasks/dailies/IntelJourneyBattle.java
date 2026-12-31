package dev.frostguard.tasks.dailies;

import java.util.Locale;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;

/** The Auto control stays on screen while an Intel Journey battle is still running. */
final class IntelJourneyBattle {

    static final AreaData AUTO_AREA = AreaData.of(620, 850, 700, 900);
    static final OcrSettingsData AUTO_TEXT = OcrSettingsData.builder()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .build();
    /** A battle left on x1 speed can outlast the normal result wait. */
    static final long EXTRA_WAIT_MILLIS = 45_000L;

    private IntelJourneyBattle() {
    }

    static boolean isRunning(String ocrText) {
        return ocrText != null && ocrText.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "").equals("auto");
    }
}
