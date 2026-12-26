package dev.frostguard.tasks.events;

import java.awt.Color;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.convert.GameTimeUtils;

/**
 * The "Event Coming Soon" panel of an Events tab. The label must be read before the timer is
 * trusted, because a running event shows its remaining time in the same format.
 */
final class EventStartCountdown {

    static final AreaData LABEL_AREA = AreaData.of(200, 808, 520, 848);
    static final AreaData TIMER_AREA = AreaData.of(180, 855, 540, 910);
    static final OcrSettingsData LABEL_TEXT = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .stripBackground(true)
            .setTextColor(new Color(255, 255, 255))
            .build();
    static final OcrSettingsData TIMER_TEXT = LeftMenuTextSettings.WHITE_DURATION;
    /** Tabs are listed only shortly before they start, so a longer time is a misread. */
    static final Duration LONGEST = Duration.ofDays(7);

    private static final Pattern FULL_TIMER = Pattern.compile("(\\d{1,2}d)?\\d{1,2}:[0-5]\\d:[0-5]\\d");

    private EventStartCountdown() {
    }

    static boolean isLabel(String text) {
        return text != null
                && text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "").contains("comingsoon");
    }

    static boolean isTimer(String text) {
        return text != null && FULL_TIMER.matcher(text.replaceAll("\\s+", "")).matches()
                && parse(text).compareTo(LONGEST) <= 0;
    }

    static Duration parse(String text) {
        return GameTimeUtils.parseDuration(text);
    }
}
