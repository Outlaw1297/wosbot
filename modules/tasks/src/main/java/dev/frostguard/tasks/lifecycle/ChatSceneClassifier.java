package dev.frostguard.tasks.lifecycle;

import java.awt.image.BufferedImage;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.ImageConverter;

/**
 * Recognizes a story scene shown as chat messages, by layout rather than by speaker or text: a
 * white bubble with dark text, a blue name plate on exactly one side, and no white below the bubble.
 */
final class ChatSceneClassifier {

    private static final double MIN_BUBBLE_WHITE = 0.60;
    private static final double MAX_BUBBLE_WHITE = 0.90;
    private static final double MIN_NAME_BLUE = 0.50;
    /** A plate carries white lettering; a solid blue panel does not and fills the area. */
    private static final double MAX_NAME_BLUE = 0.85;
    private static final double MAX_OTHER_SIDE_BLUE = 0.10;
    private static final double MAX_BELOW_WHITE = 0.05;

    private ChatSceneClassifier() {
    }

    static boolean isChatMessage(RawImageData capture) {
        if (capture == null) {
            return false;
        }
        BufferedImage image = ImageConverter.toBufferedImage(capture);
        double bubble = ratio(image, CommonGameAreas.STARTUP_CHAT_BUBBLE_AREA, ChatSceneClassifier::isWhite);
        double below = ratio(image, CommonGameAreas.STARTUP_CHAT_BELOW_BUBBLE_AREA, ChatSceneClassifier::isWhite);
        double left = ratio(image, CommonGameAreas.STARTUP_CHAT_LEFT_NAME_AREA, ChatSceneClassifier::isPlateBlue);
        double right = ratio(image, CommonGameAreas.STARTUP_CHAT_RIGHT_NAME_AREA, ChatSceneClassifier::isPlateBlue);
        double speaker = Math.max(left, right);
        return bubble >= MIN_BUBBLE_WHITE && bubble <= MAX_BUBBLE_WHITE
                && below <= MAX_BELOW_WHITE
                && speaker >= MIN_NAME_BLUE && speaker <= MAX_NAME_BLUE
                && Math.min(left, right) <= MAX_OTHER_SIDE_BLUE;
    }

    /** Taps only while a fresh frame still shows a message. Returns the number of taps sent. */
    static int advance(Supplier<RawImageData> frames, Runnable tapAndSettle, int maxTaps) {
        int taps = 0;
        while (taps < maxTaps && isChatMessage(frames.get())) {
            tapAndSettle.run();
            taps++;
        }
        return taps;
    }

    private static double ratio(BufferedImage image, AreaData area, IntPredicate matcher) {
        int width = area.bottomRight().getX() - area.topLeft().getX() + 1;
        int height = area.bottomRight().getY() - area.topLeft().getY() + 1;
        return (double) PixelStats.count(image, area, matcher) / (width * height);
    }

    private static boolean isWhite(int rgb) {
        return (rgb >> 16 & 0xFF) > 235 && (rgb >> 8 & 0xFF) > 235 && (rgb & 0xFF) > 235;
    }

    private static boolean isPlateBlue(int rgb) {
        int blue = rgb & 0xFF;
        return blue > 120 && blue - (rgb >> 16 & 0xFF) > 50;
    }
}
