package dev.frostguard.tasks.events;

import java.awt.Color;
import java.time.LocalDateTime;
import java.util.Locale;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.OcrSettingsData.TextLayout;
import dev.frostguard.vision.convert.GameTimeUtils;

/** The Hero's Mission tab can open on the coming-soon preview before the reward track exists. */
final class HeroMissionPreview {
    // 9 November 2026, 720x1280: "Event Coming Soon" sits over the artwork, with the clock directly under it.
    static final AreaData HEADING = AreaData.of(210, 785, 520, 830);
    static final AreaData TIMER = AreaData.of(240, 825, 500, 880);
    static final OcrSettingsData HEADING_TEXT = OcrSettingsData.builder()
            .allowedGlyphs("EventComingSoon ")
            .textLayout(TextLayout.SINGLE_LINE)
            .isolateForeground(true)
            .targetColor(Color.WHITE)
            .build();
    private static final long OPEN_BUFFER_SECONDS = 60;
    private static final long UNREADABLE_TIMER_MINUTES = 30;
    private static final long MAX_COUNTDOWN_SECONDS = 48L * 60 * 60;

    private HeroMissionPreview() { }

    static boolean comingSoon(String heading) {
        if (heading == null) return false;
        String normalized = heading.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("coming") || normalized.contains("soon");
    }

    static LocalDateTime nextCheck(LocalDateTime now, String timerText) {
        long seconds = GameTimeUtils.timeStringToSeconds(timerText);
        if (seconds < 0 || seconds > MAX_COUNTDOWN_SECONDS) return now.plusMinutes(UNREADABLE_TIMER_MINUTES);
        return now.plusSeconds(seconds + OPEN_BUFFER_SECONDS);
    }
}
