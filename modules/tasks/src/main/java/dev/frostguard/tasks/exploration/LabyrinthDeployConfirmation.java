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
 * button is accepted.
 */
final class LabyrinthDeployConfirmation {

    private static final int TITLE_THRESHOLD = 90;
    private static final int MIN_BLUE_PIXELS = 4_000;
    private static final List<String> SUBJECTS = List.of("troop", "squad", "capacity", "deploy", "formation");
    private static final List<String> PROMPTS = List.of("anyway", "continue", "proceed", "still");
    private static final List<String> REJECTED = List.of(
            "gem", "buy", "purchase", "spend", "cost", "quit", "save", "exit", "pay");
    private static final Set<String> ACCEPT_LABELS = Set.of("confirm", "continue", "deploy", "ok", "yes");

    private LabyrinthDeployConfirmation() {
    }

    record Evidence(boolean present, boolean accepted, String body, String left, String right) {
        static Evidence absent() {
            return new Evidence(false, false, "", "", "");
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
        String left = read(frame, CommonGameAreas.CONFIRMATION_DIALOG_LEFT_LABEL, false);
        String right = read(frame, CommonGameAreas.CONFIRMATION_DIALOG_RIGHT_LABEL, false);
        boolean blue = bluePixels(ImageConverter.toBufferedImage(frame),
                CommonGameAreas.CONFIRMATION_DIALOG_RIGHT_LABEL) >= MIN_BLUE_PIXELS;
        return new Evidence(true, blue && accepts(body, left, right), body, left, right);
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
