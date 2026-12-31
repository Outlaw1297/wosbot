package dev.frostguard.tasks.exploration;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * The Confirmation raised by Deploy when a Labyrinth squad is below capacity.
 * The same dialog frame is used for Quit game, unsaved formations, and gem
 * purchases, so only a troop or squad prompt with Cancel and a blue confirm
 * button, or the squad-capacity prompt with a single blue Continue, is accepted.
 */
final class LabyrinthDeployConfirmation {

    private static final int TITLE_THRESHOLD = 90;
    private static final int MIN_BLUE_PIXELS = 4_000;
    private static final int MIN_CENTER_BLUE_PIXELS = 7_000;
    private static final int MAX_EDGE_BLUE_PIXELS = 500;
    private static final List<String> SUBJECTS = List.of("troop", "squad", "capacity", "deploy", "formation");
    private static final List<String> PROMPTS = List.of("anyway", "continue", "proceed", "still");
    private static final List<String> REJECTED = List.of(
            "gem", "buy", "purchase", "spend", "cost", "quit", "save", "exit", "pay");
    private static final Set<String> ACCEPT_LABELS = Set.of("confirm", "continue", "deploy", "ok", "yes");

    private LabyrinthDeployConfirmation() {
    }

    /** {@code confirm} is the button to tap when accepted, otherwise null. */
    record Evidence(boolean present, AreaData confirm, String body, String left, String right, String center) {
        static Evidence absent() {
            return new Evidence(false, null, "", "", "", "");
        }

        boolean accepted() {
            return confirm != null;
        }

        String describe() {
            String labels = center.isBlank()
                    ? "left='" + left + "' right='" + right + "'"
                    : "center='" + center + "'";
            return "body='" + body + "' " + labels;
        }
    }

    static Evidence inspect(RawImageData frame) {
        if (frame == null) {
            return Evidence.absent();
        }
        AreaData titleArea = CommonGameAreas.CONFIRMATION_DIALOG_TITLE;
        ImageSearchResultData title = OpenCvPatternLocator.locatePattern(frame,
                TemplatesEnum.DEPLOY_CONFIRMATION_DIALOG.getTemplate(),
                titleArea.topLeft(), titleArea.bottomRight(), TITLE_THRESHOLD);
        if (title == null || !title.isFound()) {
            return Evidence.absent();
        }
        String body = read(frame, CommonGameAreas.CONFIRMATION_DIALOG_BODY, true);
        BufferedImage image = ImageConverter.toBufferedImage(frame);
        AreaData centerArea = CommonGameAreas.CONFIRMATION_DIALOG_CENTER_LABEL;
        if (bluePixels(image, centerArea) >= MIN_CENTER_BLUE_PIXELS
                && bluePixels(image, CommonGameAreas.CONFIRMATION_DIALOG_RIGHT_EDGE) <= MAX_EDGE_BLUE_PIXELS) {
            String center = read(frame, centerArea, false);
            return new Evidence(true, acceptsSingle(body, center) ? centerArea : null, body, "", "", center);
        }
        String left = read(frame, CommonGameAreas.CONFIRMATION_DIALOG_LEFT_LABEL, false);
        AreaData rightArea = CommonGameAreas.CONFIRMATION_DIALOG_RIGHT_LABEL;
        String right = read(frame, rightArea, false);
        boolean blue = bluePixels(image, rightArea) >= MIN_BLUE_PIXELS;
        return new Evidence(true, blue && accepts(body, left, right) ? rightArea : null, body, left, right, "");
    }

    /** "Some of your squads still have available capacity ... Continue anyway?" with one Continue button. */
    static boolean acceptsSingle(String body, String center) {
        String text = letters(body);
        return "continue".equals(letters(center))
                && text.contains("capacity")
                && text.contains("continueanyway")
                && REJECTED.stream().noneMatch(text::contains);
    }

    static boolean accepts(String body, String left, String right) {
        String text = letters(body);
        if (!"cancel".equals(letters(left)) || !ACCEPT_LABELS.contains(letters(right))) {
            return false;
        }
        if (REJECTED.stream().anyMatch(text::contains)) {
            return false;
        }
        return SUBJECTS.stream().anyMatch(text::contains) && PROMPTS.stream().anyMatch(text::contains);
    }

    private static String letters(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }

    private static String read(RawImageData frame, AreaData area, boolean body) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(),
                    body ? CommonOCRSettings.CONFIRMATION_BODY_SETTINGS : CommonOCRSettings.BUTTON_LABEL_SETTINGS);
            return text == null ? "" : text.trim().replace('\n', ' ');
        } catch (OcrException failure) {
            return "";
        }
    }

    private static int bluePixels(BufferedImage frame, AreaData area) {
        int count = 0;
        for (int y = area.topLeft().getY(); y < area.bottomRight().getY(); y++) {
            for (int x = area.topLeft().getX(); x < area.bottomRight().getX(); x++) {
                int rgb = frame.getRGB(x, y);
                int red = (rgb >> 16) & 0xFF;
                int green = (rgb >> 8) & 0xFF;
                int blue = rgb & 0xFF;
                if (blue > 180 && blue > red + 80 && green > 100) {
                    count++;
                }
            }
        }
        return count;
    }
}
