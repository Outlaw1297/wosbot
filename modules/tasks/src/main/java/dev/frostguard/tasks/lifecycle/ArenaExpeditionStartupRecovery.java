package dev.frostguard.tasks.lifecycle;

import java.util.Locale;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * Season-start Arena of Expedition tutorial stuck under Initialize.
 * Back alone fails while the finger requires Def. Lineup: Skip intro → Def.
 * Lineup → Skip formation intro → Save → Back out.
 */
final class ArenaExpeditionStartupRecovery {

    static final PointData HEADER_TOP_LEFT = new PointData(90, 15);
    static final PointData HEADER_BOTTOM_RIGHT = new PointData(520, 75);
    static final PointData SKIP_TOP_LEFT = new PointData(537, 44);
    static final PointData SKIP_BOTTOM_RIGHT = new PointData(715, 140);
    /** Measured on the 14 Dec 2026 initialize-blocked ranking frame (720x1280). */
    static final PointData DEF_LINEUP_TOP_LEFT = new PointData(580, 1160);
    static final PointData DEF_LINEUP_BOTTOM_RIGHT = new PointData(690, 1255);
    static final PointData SAVE_TOP_LEFT = new PointData(480, 1170);
    static final PointData SAVE_BOTTOM_RIGHT = new PointData(690, 1260);
    static final PointData SAVE_LABEL_TOP_LEFT = new PointData(500, 1185);
    static final PointData SAVE_LABEL_BOTTOM_RIGHT = new PointData(680, 1255);
    static final PointData BACK_TOP_LEFT = new PointData(30, 20);
    static final PointData BACK_BOTTOM_RIGHT = new PointData(72, 60);
    static final PointData HAND_SEARCH_TOP_LEFT = new PointData(450, 980);
    static final PointData HAND_SEARCH_BOTTOM_RIGHT = new PointData(719, 1279);
    static final int PATTERN_THRESHOLD = 80;
    static final int HAND_CLICK_OFFSET_X = -73;
    static final int HAND_CLICK_OFFSET_Y = 88;
    static final int MAX_FLOW_STEPS = 10;

    private ArenaExpeditionStartupRecovery() {
    }

    enum Screen {
        NONE,
        ARENA_OF_EXPEDITION,
        DEFENSIVE_FORMATION
    }

    enum NextAction {
        NONE,
        TAP_SKIP,
        TAP_DEF_LINEUP,
        TAP_SAVE,
        TAP_BACK
    }

    record OverlayEvidence(
            ImageSearchResultData skip,
            ImageSearchResultData hand,
            ImageSearchResultData handMirror) {
    }

    static Screen classifyHeader(String headerText) {
        if (isDefensiveFormationHeaderText(headerText)) {
            return Screen.DEFENSIVE_FORMATION;
        }
        if (isArenaExpeditionHeaderText(headerText)) {
            return Screen.ARENA_OF_EXPEDITION;
        }
        return Screen.NONE;
    }

    static boolean isArenaExpeditionHeaderText(String headerText) {
        if (headerText == null || headerText.isBlank()) {
            return false;
        }
        String normalized = headerText.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("arena") && normalized.contains("expedition");
    }

    static boolean isDefensiveFormationHeaderText(String headerText) {
        if (headerText == null || headerText.isBlank()) {
            return false;
        }
        String normalized = headerText.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("defensive") && normalized.contains("formation");
    }

    static boolean looksLikeSaveLabel(String labelText) {
        if (labelText == null || labelText.isBlank()) {
            return false;
        }
        String normalized = labelText.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("save");
    }

    static OverlayEvidence inspectOverlays(RawImageData frame) {
        if (frame == null) {
            return new OverlayEvidence(
                    ImageSearchResultData.miss(),
                    ImageSearchResultData.miss(),
                    ImageSearchResultData.miss());
        }
        ImageSearchResultData skip = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.SKIP_TUTORIAL_BUTTON.getTemplate(),
                SKIP_TOP_LEFT,
                SKIP_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        ImageSearchResultData hand = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.SKIP_TUTORIAL_HAND.getTemplate(),
                HAND_SEARCH_TOP_LEFT,
                HAND_SEARCH_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        ImageSearchResultData mirror = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.SKIP_TUTORIAL_HAND_MIRROR.getTemplate(),
                HAND_SEARCH_TOP_LEFT,
                HAND_SEARCH_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        return new OverlayEvidence(skip, hand, mirror);
    }

    static OverlayEvidence inspectOverlays(byte[] frameBytes) {
        if (frameBytes == null || frameBytes.length == 0) {
            return new OverlayEvidence(
                    ImageSearchResultData.miss(),
                    ImageSearchResultData.miss(),
                    ImageSearchResultData.miss());
        }
        ImageSearchResultData skip = OpenCvPatternLocator.locatePattern(
                frameBytes,
                TemplatesEnum.SKIP_TUTORIAL_BUTTON.getTemplate(),
                SKIP_TOP_LEFT,
                SKIP_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        ImageSearchResultData hand = OpenCvPatternLocator.locatePattern(
                frameBytes,
                TemplatesEnum.SKIP_TUTORIAL_HAND.getTemplate(),
                HAND_SEARCH_TOP_LEFT,
                HAND_SEARCH_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        ImageSearchResultData mirror = OpenCvPatternLocator.locatePattern(
                frameBytes,
                TemplatesEnum.SKIP_TUTORIAL_HAND_MIRROR.getTemplate(),
                HAND_SEARCH_TOP_LEFT,
                HAND_SEARCH_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        return new OverlayEvidence(skip, hand, mirror);
    }

    /**
     * Chooses the next tutorial/recovery tap. Skip wins over Def. Lineup / Save
     * because Bahiti covers those controls. After Save, defensive formation uses
     * Back instead of tapping Save again.
     */
    static NextAction decideNextAction(
            Screen screen,
            OverlayEvidence overlays,
            boolean formationAlreadySaved) {
        if (screen == Screen.NONE) {
            return NextAction.NONE;
        }
        if (overlays != null && overlays.skip() != null && overlays.skip().isFound()) {
            return NextAction.TAP_SKIP;
        }
        if (screen == Screen.ARENA_OF_EXPEDITION) {
            if (overlays != null
                    && ((overlays.hand() != null && overlays.hand().isFound())
                            || (overlays.handMirror() != null && overlays.handMirror().isFound()))) {
                return NextAction.TAP_DEF_LINEUP;
            }
            // Ranking without Skip/hand: leave with Back (previous recovery path).
            return NextAction.TAP_BACK;
        }
        if (screen == Screen.DEFENSIVE_FORMATION) {
            if (formationAlreadySaved) {
                return NextAction.TAP_BACK;
            }
            // Fixed Save ROI is used even when OCR misses the label.
            return NextAction.TAP_SAVE;
        }
        return NextAction.NONE;
    }

    static PointData handTapTarget(OverlayEvidence overlays) {
        if (overlays == null) {
            return null;
        }
        if (overlays.hand() != null && overlays.hand().isFound() && overlays.hand().getPoint() != null) {
            PointData handPoint = overlays.hand().getPoint();
            return new PointData(
                    handPoint.getX() + HAND_CLICK_OFFSET_X,
                    handPoint.getY() + HAND_CLICK_OFFSET_Y);
        }
        if (overlays.handMirror() != null
                && overlays.handMirror().isFound()
                && overlays.handMirror().getPoint() != null) {
            PointData handPoint = overlays.handMirror().getPoint();
            return new PointData(
                    handPoint.getX() - HAND_CLICK_OFFSET_X,
                    handPoint.getY() + HAND_CLICK_OFFSET_Y);
        }
        return null;
    }
}
