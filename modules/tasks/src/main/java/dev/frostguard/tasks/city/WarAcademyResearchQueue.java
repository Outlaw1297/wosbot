package dev.frostguard.tasks.city;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Reads the War Academy Research row. Research Center and War Academy share
 * one sidebar icon, so the row is identified by its title rather than the
 * uppermost match used for regular research.
 */
final class WarAcademyResearchQueue {

    enum State { IDLE, RUNNING, UNKNOWN, ABSENT }

    record Reading(State state, Duration remaining, String text) {
    }

    private static final int TITLE_LEFT = 95;
    private static final int TITLE_RIGHT = 358;
    private static final int TITLE_TOP = -28;
    private static final int TITLE_BOTTOM = 2;
    private static final int STATE_LEFT = 95;
    private static final int STATE_RIGHT = 358;
    private static final int STATE_TOP = -2;
    private static final int STATE_BOTTOM = 30;

    private WarAcademyResearchQueue() {
    }

    static Reading read(RawImageData frame) {
        if (frame == null) {
            return new Reading(State.UNKNOWN, null, "no frame");
        }
        AreaData column = CommonGameAreas.SIDEBAR_ROW_ICON_COLUMN;
        List<ImageSearchResultData> icons = OpenCvPatternLocator.locateAllPatterns(
                frame,
                TemplatesEnum.GAME_HOME_SHORTCUTS_RESEARCH_CENTER.getTemplate(),
                column.topLeft(),
                column.bottomRight(),
                TrainingSidebarRow.ICON_THRESHOLD,
                5);
        if (icons == null || icons.isEmpty()) {
            return new Reading(State.UNKNOWN, null, "research row icon not found");
        }
        ImageSearchResultData warAcademy = null;
        String titles = "";
        for (ImageSearchResultData icon : icons) {
            if (icon == null || !icon.isFound() || icon.getPoint() == null) {
                continue;
            }
            String title = ocr(frame, titleArea(icon.getPoint()), LeftMenuTextSettings.WHITE_SETTINGS);
            titles = titles + "[" + title + "]";
            if (namesWarAcademy(title)) {
                warAcademy = icon;
                break;
            }
        }
        if (warAcademy == null) {
            // A finished Research Center leaves only the War Academy row, and OCR
            // can miss the title while the remaining icon is still War Academy.
            if (icons.size() == 1 && icons.get(0).isFound()) {
                warAcademy = icons.get(0);
            } else {
                return new Reading(State.ABSENT, null, titles.isBlank() ? "war academy row absent" : titles);
            }
        }
        int y = warAcademy.getPoint().getY();
        AreaData state = new AreaData(new PointData(STATE_LEFT, y + STATE_TOP),
                new PointData(STATE_RIGHT, y + STATE_BOTTOM));
        String timer = ocr(frame, state, LeftMenuTextSettings.WHITE_DAY_DURATION);
        Duration remaining = ResearchSidebarQueue.countdown(timer);
        if (remaining != null) {
            return new Reading(State.RUNNING, remaining, timer);
        }
        String idle = ocr(frame, state, LeftMenuTextSettings.WHITE_SETTINGS);
        if (idle.toLowerCase(Locale.ROOT).contains("idle")) {
            return new Reading(State.IDLE, null, idle);
        }
        return new Reading(State.UNKNOWN, null, timer + " / " + idle);
    }

    static boolean namesWarAcademy(String title) {
        String normalized = title == null ? "" : title.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("war") || normalized.contains("acad");
    }

    private static AreaData titleArea(PointData icon) {
        return new AreaData(
                new PointData(TITLE_LEFT, icon.getY() + TITLE_TOP),
                new PointData(TITLE_RIGHT, icon.getY() + TITLE_BOTTOM));
    }

    private static String ocr(RawImageData frame, AreaData area, dev.frostguard.api.domain.OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text.trim();
        } catch (OcrException failure) {
            return "";
        }
    }
}
