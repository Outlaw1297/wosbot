package dev.frostguard.tasks.city;

import java.time.Duration;
import java.util.Locale;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Reads the Tech Research row of the City sidebar relative to its icon.
 * Idle is white text, Upgrading is orange, and a running research shows a
 * white countdown over a green and black bar.
 */
final class ResearchSidebarQueue {

    enum State { IDLE, RUNNING, UPGRADING, UNKNOWN }

    record Reading(State state, Duration remaining, String text) {
    }

    private static final int STATE_LEFT = 95;
    private static final int STATE_RIGHT = 358;
    private static final int STATE_TOP = -2;
    private static final int STATE_BOTTOM = 30;
    // A tighter second crop recovers countdowns the wide crop clips.
    private static final int TIMER_LEFT = 160;
    private static final int TIMER_RIGHT = 310;
    private static final int TIMER_TOP = -10;
    private static final int TIMER_BOTTOM = 20;

    private ResearchSidebarQueue() {
    }

    static Reading read(RawImageData frame) {
        if (frame == null) {
            return new Reading(State.UNKNOWN, null, "no frame");
        }
        AreaData column = CommonGameAreas.SIDEBAR_ROW_ICON_COLUMN;
        ImageSearchResultData icon = OpenCvPatternLocator.locatePattern(frame,
                TemplatesEnum.GAME_HOME_SHORTCUTS_RESEARCH_CENTER.getTemplate(),
                column.topLeft(), column.bottomRight(), TrainingSidebarRow.ICON_THRESHOLD);
        if (icon == null || !icon.isFound() || icon.getPoint() == null) {
            return new Reading(State.UNKNOWN, null, "research row icon not found");
        }
        int y = icon.getPoint().getY();
        AreaData state = new AreaData(new PointData(STATE_LEFT, y + STATE_TOP),
                new PointData(STATE_RIGHT, y + STATE_BOTTOM));

        String timer = ocr(frame, state, LeftMenuTextSettings.WHITE_DAY_DURATION);
        Duration remaining = countdown(timer);
        if (remaining != null) {
            return new Reading(State.RUNNING, remaining, timer);
        }
        String idle = ocr(frame, state, LeftMenuTextSettings.WHITE_SETTINGS);
        if (idle.toLowerCase(Locale.ROOT).contains("idle")) {
            return new Reading(State.IDLE, null, idle);
        }
        String upgrading = ocr(frame, state, LeftMenuTextSettings.ORANGE_SETTINGS);
        if (upgrading.toLowerCase(Locale.ROOT).contains("upgrad")) {
            return new Reading(State.UPGRADING, upgradeRemaining(frame), upgrading);
        }
        AreaData tight = new AreaData(new PointData(TIMER_LEFT, y + TIMER_TOP),
                new PointData(TIMER_RIGHT, y + TIMER_BOTTOM));
        String retry = ocr(frame, tight, LeftMenuTextSettings.WHITE_DAY_DURATION);
        remaining = countdown(retry);
        if (remaining != null) {
            return new Reading(State.RUNNING, remaining, retry);
        }
        return new Reading(State.UNKNOWN, null, timer + " / " + idle + " / " + upgrading);
    }

    /** Complete sidebar countdown, accepting the I or l that OCR reads for a leading 1 day. */
    static Duration countdown(String text) {
        if (text == null) {
            return null;
        }
        String compact = text.replaceAll("\\s+", "").replaceFirst("^[Il]d", "1d");
        return TrainingCampBusyRead.countdown(compact);
    }

    private static Duration upgradeRemaining(RawImageData frame) {
        for (CampUpgradeRow row : CampUpgradeRow.ROWS) {
            if (CampUpgradeRow.titleNamesResearchCenter(ocr(frame, row.title(), LeftMenuTextSettings.PALE_BLUE_TITLE))) {
                return countdown(ocr(frame, row.timer(), LeftMenuTextSettings.WHITE_DAY_DURATION));
            }
        }
        return null;
    }

    private static String ocr(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text.trim();
        } catch (OcrException failure) {
            return "";
        }
    }
}
