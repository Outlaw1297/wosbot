package dev.frostguard.engine.nav;

import dev.frostguard.api.domain.OcrSettingsData;

import java.awt.Color;

// Tesseract presets tuned for reading the left slide-out menu overlay.
// Each configuration targets a specific text colour. Caller must reuse
// frames explicitly if reading multiple regions in one pass.
public final class LeftMenuTextSettings {

    private LeftMenuTextSettings() {}

    private static final String LETTERS =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";

    // alphabetic readers
    public static final OcrSettingsData WHITE_SETTINGS =
            alphabeticPreset(255, 255, 255);

    public static final OcrSettingsData GREEN_TEXT_SETTINGS =
            alphabeticPreset(0, 193, 0);

    public static final OcrSettingsData ORANGE_SETTINGS =
            alphabeticPreset(237, 138, 33);

    public static final OcrSettingsData RED_SETTINGS =
            OcrSettingsData.builder()
                    .setRemoveBackground(true)
                    .setTextColor(new Color(243, 59, 59))
                    .build();

    // Pale blue row titles such as "Infantry Camp Upgrading"; the white
    // alphabetic preset drops most of these glyphs.
    public static final OcrSettingsData PALE_BLUE_TITLE =
            OcrSettingsData.builder()
                    .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
                    .setRemoveBackground(true)
                    .setTextColor(new Color(205, 235, 250))
                    .setAllowedChars(LETTERS + " ")
                    .build();

    // numeric readers
    public static final OcrSettingsData WHITE_DURATION =
            numericPreset("0123456789:d");

    public static final OcrSettingsData WHITE_NUMBERS =
            numericPreset("0123456789d");

    // A lone "1" before "d" reads as I or l in the sidebar font; without them
    // in the alphabet Tesseract drops it and "1d 10:23:23" becomes "d102323".
    // GameTimeUtils turns a leading "Id"/"ld" back into "1d".
    public static final OcrSettingsData WHITE_DAY_DURATION =
            numericPreset("0123456789:dIl");

    public static final OcrSettingsData WHITE_ONLY_NUMBERS =
            numericPreset("0123456789");

    private static OcrSettingsData alphabeticPreset(int r, int g, int b) {
        return OcrSettingsData.builder()
                .setRemoveBackground(true)
                .setTextColor(new Color(r, g, b))
                .setAllowedChars(LETTERS)
                .build();
    }

    private static OcrSettingsData numericPreset(String allowedChars) {
        return OcrSettingsData.builder()
                .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
                .setRemoveBackground(true)
                .setTextColor(new Color(255, 255, 255))
                .setAllowedChars(allowedChars)
                .build();
    }
}
