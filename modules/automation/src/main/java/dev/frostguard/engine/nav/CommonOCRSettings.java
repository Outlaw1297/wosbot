package dev.frostguard.engine.nav;

import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.OcrSettingsData.TextLayout;

import java.awt.Color;
import java.util.regex.Pattern;

// Shared OCR presets and regex helpers for OCR-based game-state readers.
public final class CommonOCRSettings {

    public static final OcrSettingsData FISHING_DEPTH_SETTINGS = OcrSettingsData.builder()
            .textLayout(TextLayout.SINGLE_WORD).allowedGlyphs("0123456789mM").build();
    public static final OcrSettingsData FISHING_CURRENT_DEPTH_SETTINGS = FISHING_DEPTH_SETTINGS.toConfigurator()
            .textLayout(TextLayout.SINGLE_LINE).isolateForeground(true).targetColor(java.awt.Color.WHITE).build();
    public static final OcrSettingsData FISHING_RESULT_SETTINGS = OcrSettingsData.builder()
            .textLayout(TextLayout.SINGLE_LINE).allowedGlyphs("HaulExit ").build();

    private CommonOCRSettings() {}

    private static final String LATIN_LETTERS =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ ";

    // Shop labels can wrap to multiple lines and selected/unselected tabs use different colours.
    public static final OcrSettingsData SHOP_TAB_TEXT_SETTINGS =
            OcrSettingsData.builder()
                    .textLayout(TextLayout.SPARSE)
                    .allowedGlyphs(LATIN_LETTERS)
                    .build();

    // World march panel header "Marching 6/6": white text over a translucent panel.
    public static final OcrSettingsData MARCH_PANEL_HEADER_SETTINGS =
            buildConfig("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789/ ",
                    true, 255, 255, 255, TextLayout.SINGLE_LINE);

    // Island Marketplace banner: "Refreshes In: 6d 00:05:56"
    public static final OcrSettingsData MARKETPLACE_REFRESH_SETTINGS =
            buildConfig("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789: ",
                    true, 255, 255, 255, TextLayout.SINGLE_LINE);

    public static final OcrSettingsData SURVIVOR_STATUS_BUILDING_NAME_SETTINGS =
            OcrSettingsData.builder()
                    .textLayout(TextLayout.SINGLE_LINE)
                    .allowedGlyphs(LATIN_LETTERS)
                    .build();

    // White panel titles such as "Overview" and "Task List" on the blue header.
    public static final OcrSettingsData WHITE_PANEL_TITLE_SETTINGS =
            buildConfig(LATIN_LETTERS, true, 255, 255, 255, TextLayout.SINGLE_LINE);

    // Result-overlay exit hints can be centered with decorative spacing and are English in this scope.
    public static final OcrSettingsData STARTUP_EXIT_HINT_SETTINGS =
            OcrSettingsData.builder()
                    .textLayout(TextLayout.SPARSE)
                    .allowedGlyphs(LATIN_LETTERS)
                    .build();

    // Body text of the standard Confirmation dialog, which wraps over several lines.
    public static final OcrSettingsData CONFIRMATION_BODY_SETTINGS =
            OcrSettingsData.builder()
                    .textLayout(TextLayout.TEXT_BLOCK)
                    .allowedGlyphs(LATIN_LETTERS)
                    .build();

    // Single-line caption such as "Heal" on a hex action button. The SPARSE layout above reads it as blank.
    public static final OcrSettingsData BUTTON_LABEL_SETTINGS =
            OcrSettingsData.builder()
                    .textLayout(TextLayout.SINGLE_LINE)
                    .allowedGlyphs(LATIN_LETTERS)
                    .build();

    // Count or bracketed number such as "1,234" or "(0)"; letter-only presets can never return digits.
    public static final OcrSettingsData COUNT_TEXT_SETTINGS =
            OcrSettingsData.builder()
                    .textLayout(TextLayout.SINGLE_LINE)
                    .allowedGlyphs("0123456789,.()/ ")
                    .build();

    // stamina fraction: "123/500" style
    // Dark "+1,360" reward labels. Keeping "+" in the glyphs stops it being read as a leading 1.
    public static final OcrSettingsData PLUS_POINTS_SETTINGS =
            buildConfig("+0123456789,", false, 0, 0, 0, TextLayout.SINGLE_LINE);

    // Tightly cropped HH:MM:SS countdowns whose color isolation drops the colons.
    public static final OcrSettingsData RAW_COUNTDOWN_SETTINGS =
            buildConfig("0123456789:", false, 0, 0, 0, TextLayout.SINGLE_LINE);

    public static final OcrSettingsData STAMINA_FRACTION_SETTINGS =
            buildConfig("0123456789/", true, 255, 255, 255, TextLayout.SINGLE_LINE);

    // HUD stamina can exceed the cap and include a thousands separator.
    public static final OcrSettingsData HUD_STAMINA_FRACTION_SETTINGS =
            buildConfig("0123456789/,", true, 255, 255, 255, TextLayout.SINGLE_LINE);

    // Left side of the HUD stamina fraction. SINGLE_LINE drops or misreads 7s here,
    // so the isolated and raw word reads must agree.
    public static final OcrSettingsData HUD_STAMINA_NUMERATOR_SETTINGS =
            buildConfig("0123456789,", true, 255, 255, 255, TextLayout.SINGLE_WORD);
    public static final OcrSettingsData HUD_STAMINA_NUMERATOR_RAW_SETTINGS =
            buildConfig("0123456789,", false, 0, 0, 0, TextLayout.SINGLE_LINE);

    // spent stamina: digits only, near-white foreground
    public static final OcrSettingsData SPENT_STAMINA_SETTINGS =
            buildSpentStaminaConfig();

    // Keeps the glyph's dark outline; the isolated mask often loses a lone "9".
    public static final OcrSettingsData SPENT_STAMINA_PLAIN_SETTINGS = OcrSettingsData.builder()
            .textLayout(TextLayout.SINGLE_LINE)
            .isolateForeground(false)
            .allowedGlyphs("0123456789")
            .build();

    // Mystery Shop badge counter: near-white digits, optional thousands comma.
    // Measured glyphs are about (232, 235, 238), inside the channel tolerance of white.
    public static final OcrSettingsData MYSTERY_BADGE_BALANCE_SETTINGS =
            buildConfig("0123456789,", true, 255, 255, 255, TextLayout.SINGLE_LINE);

    // White outlined amount on a coloured control or header, such as the Buy dialog total "4,500".
    public static final OcrSettingsData WHITE_AMOUNT_SETTINGS = MYSTERY_BADGE_BALANCE_SETTINGS;

    // travel time: "12:34:56" in white, next to a clock icon that has no white pixel at all
    public static final OcrSettingsData TRAVEL_TIME_SETTINGS =
            buildConfig("0123456789:", true, 255, 255, 255, TextLayout.SINGLE_LINE);

    // march queue countdown: "00:01:53" or "1d 03:25:57" in white on the progress bar
    public static final OcrSettingsData MARCH_QUEUE_TIMER_SETTINGS =
            buildConfig("0123456789:d", true, 255, 255, 255, TextLayout.SINGLE_LINE);

    // City Bonus Wars active shield bar: white "HH:MM:SS" on a green progress strip.
    public static final OcrSettingsData CITY_SHIELD_TIMER_SETTINGS =
            buildConfig("0123456789:", true, 255, 255, 255, TextLayout.SINGLE_LINE);

    // Shield catalog titles such as "2h Shield" / "24h Shield".
    public static final OcrSettingsData CITY_SHIELD_CATALOG_SETTINGS =
            buildConfig("0123456789hShield ",
                    false, 255, 255, 255, TextLayout.SINGLE_LINE);

    // Obtain more item name such as "12h Shield" is dark text on a light dialog.
    public static final OcrSettingsData CITY_SHIELD_OBTAIN_ITEM_SETTINGS =
            buildConfig("0123456789hShieldOwned: ",
                    false, 255, 255, 255, TextLayout.TEXT_BLOCK);

    // Obtain more / Purchase dialog headers and leftover blocking dialogs.
    public static final OcrSettingsData CITY_SHIELD_DIALOG_TITLE_SETTINGS =
            buildConfig("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ ",
                    true, 255, 255, 255, TextLayout.SINGLE_LINE);

    public static final OcrSettingsData INTEL_COOLDOWN_SETTINGS =
            buildConfig("0123456789:", true, 255, 255, 255, TextLayout.SINGLE_LINE);

    // Daily sidebar status: "Intel Gain: 8" in green.
    public static final OcrSettingsData INTEL_GAIN_SETTINGS =
            buildConfig("IntelGain: 0123456789", true, 0, 193, 0, TextLayout.SINGLE_LINE);

    // red cooldown clock, isolated from illustrated skill backgrounds
    public static final OcrSettingsData RED_DURATION_SETTINGS =
            buildConfig("0123456789:", true, 243, 59, 59, TextLayout.SINGLE_LINE);

    // Select Pet power gate: red "Insufficient Power" / "N Pet Power required! Current: M"
    public static final OcrSettingsData PET_POWER_HINT_SETTINGS =
            buildConfig("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789,!:. ",
                    true, 243, 59, 59, TextLayout.SPARSE);

    // Keep raw anti-aliased glyphs: colour isolation drops the slender "1" in wrapped "1d" timers.
    public static final OcrSettingsData RED_MULTILINE_DURATION_SETTINGS =
            buildConfig("0123456789d:", false, 0, 0, 0, TextLayout.SPARSE);

    // polar terror level: dark slate digits inside a pale pill
    public static final OcrSettingsData POLAR_LEVEL_SETTINGS =
            OcrSettingsData.assembler()
                    .charWhitelist("0123456789")
                    .textLayout(TextLayout.SINGLE_LINE)
                    .stripBackground(true)
                    .setTextColor(new Color(66, 84, 108))
                    .build();

    // special rewards heading: "Special Rewards (8 left)" in white on a blue section bar
    public static final OcrSettingsData POLAR_SPECIAL_REWARDS_SETTINGS =
            buildConfig("SpecialRewardsleft0123456789() ", true,
                    255, 255, 255, TextLayout.SINGLE_LINE);

    // Expert Bonus heading: "Expert Bonus (Remaining Chests: 3)" in white on a blue section bar.
    public static final OcrSettingsData POLAR_EXPERT_BONUS_SETTINGS =
            buildConfig("ExpertBonusRemainingChests0123456789(): ", true,
                    255, 255, 255, TextLayout.SINGLE_LINE);

    // extraction pattern for pulling first integer from noisy OCR text
    public static final Pattern NUMBER_PATTERN = Pattern.compile(".*?(\\d+).*");

    private static OcrSettingsData buildConfig(String glyphs, boolean isolate,
                                               int r, int g, int b,
                                               TextLayout layout) {
        OcrSettingsData.Configurator builder = OcrSettingsData.builder()
                .allowedGlyphs(glyphs)
                .textLayout(layout);
        if (isolate) builder.isolateForeground(true).targetColor(new Color(r, g, b));
        return builder.build();
    }

    private static OcrSettingsData buildSpentStaminaConfig() {
        return OcrSettingsData.builder()
                .textLayout(TextLayout.SINGLE_LINE)
                .isolateForeground(true)
                .targetColor(new Color(254, 254, 254))
                .allowedGlyphs("0123456789")
                .build();
    }
}
