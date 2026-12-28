package dev.frostguard.engine.helper;

import java.util.Locale;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.EventDialogBlocker.FrameSampler;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.ocr.OcrEngine;

/**
 * Mia's Fortune Hut asks for a wish reward whenever Deals opens. Only a wish
 * that still reads Free is confirmed.
 */
final class FortuneHutWish {

    static final AreaData FIRST_REWARD = AreaData.of(145, 700, 200, 755);
    static final AreaData CONFIRM = AreaData.of(280, 815, 440, 865);
    static final AreaData COST = AreaData.of(280, 842, 440, 874);
    static final AreaData FOOTER = AreaData.of(60, 900, 660, 935);
    static final OcrSettingsData COST_SETTINGS = CommonOCRSettings.MARKETPLACE_REFRESH_SETTINGS;
    static final OcrSettingsData FOOTER_SETTINGS = CommonOCRSettings.BUTTON_LABEL_SETTINGS;
    private static final long SETTLE_MS = 1200L;

    interface Host {
        RawImageData capture();

        String read(RawImageData frame, AreaData area, OcrSettingsData settings);

        void tap(AreaData area);

        void waitMillis(long millis);
    }

    enum Outcome {
        ABSENT, CONFIRMED, NOT_FREE, REWARD_UNSELECTED, STILL_OPEN
    }

    record Result(Outcome outcome, RawImageData frame, String evidence) {
        boolean blocked() {
            return outcome != Outcome.ABSENT && outcome != Outcome.CONFIRMED;
        }
    }

    private FortuneHutWish() {
    }

    static Result resolve(Host host) {
        RawImageData frame = host.capture();
        if (!hasPanel(frame)) {
            return new Result(Outcome.ABSENT, frame, "");
        }
        String footer = host.read(frame, FOOTER, FOOTER_SETTINGS);
        if (!isWishFooter(footer)) {
            return new Result(Outcome.ABSENT, frame, footer);
        }
        String cost = host.read(frame, COST, COST_SETTINGS);
        if (!isFree(cost)) {
            return new Result(Outcome.NOT_FREE, frame, cost);
        }

        for (int attempt = 0; attempt < 2 && isConfirmDisabled(frame); attempt++) {
            host.tap(FIRST_REWARD);
            host.waitMillis(SETTLE_MS);
            frame = host.capture();
            if (!hasPanel(frame)) {
                return new Result(Outcome.REWARD_UNSELECTED, frame, "wish panel closed after selecting a reward");
            }
        }
        if (isConfirmDisabled(frame)) {
            return new Result(Outcome.REWARD_UNSELECTED, frame, "confirm button stayed disabled");
        }

        cost = host.read(frame, COST, COST_SETTINGS);
        if (!isFree(cost)) {
            return new Result(Outcome.NOT_FREE, frame, cost);
        }
        host.tap(CONFIRM);
        host.waitMillis(SETTLE_MS * 2);
        frame = host.capture();
        if (hasPanel(frame)) {
            return new Result(Outcome.STILL_OPEN, frame, host.read(frame, FOOTER, FOOTER_SETTINGS));
        }
        return new Result(Outcome.CONFIRMED, frame, cost);
    }

    static String recognize(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text.trim();
        } catch (Exception unreadable) {
            return "";
        }
    }

    static boolean hasPanel(RawImageData frame) {
        FrameSampler image = FrameSampler.of(frame);
        return image != null
                && image.ratio(40, 660, 105, 890, FortuneHutWish::panelPurple) >= 0.7
                && image.ratio(615, 660, 680, 890, FortuneHutWish::panelPurple) >= 0.7;
    }

    static boolean isConfirmDisabled(RawImageData frame) {
        FrameSampler image = FrameSampler.of(frame);
        return image != null && image.ratio(235, 810, 485, 872,
                rgb -> EventDialogBlocker.near(rgb, 96, 104, 114, 14)) >= 0.4;
    }

    static boolean isWishFooter(String text) {
        String normalized = normalize(text);
        return normalized.contains("wishreward") || normalized.contains("fortunetelling");
    }

    static boolean isFree(String text) {
        return "free".equals(normalize(text));
    }

    private static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static boolean panelPurple(int rgb) {
        int r = EventDialogBlocker.red(rgb);
        int g = EventDialogBlocker.green(rgb);
        int b = EventDialogBlocker.blue(rgb);
        return r >= 35 && r <= 90 && g >= 25 && g <= 85 && b >= 80 && b <= 150 && b - r >= 25;
    }
}
