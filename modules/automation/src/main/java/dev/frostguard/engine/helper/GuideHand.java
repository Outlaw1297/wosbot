package dev.frostguard.engine.helper;

import java.awt.image.BufferedImage;
import java.util.Optional;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * The game's animated pointing hand and the control under its finger.
 *
 * @param score  match score of the hand
 * @param target the small area under the finger
 * @param paid   whether the finger rests on a yellow button; those are the ones priced in gems or money
 */
public record GuideHand(double score, AreaData target, boolean paid) {

    /** Hands scored 90 or more on 50 frames of the animation; frames without one reached 87. */
    private static final int THRESHOLD = 89;
    private static final PointData SCREEN_TOP_LEFT = new PointData(0, 0);
    private static final PointData SCREEN_BOTTOM_RIGHT = new PointData(719, 1279);

    /** From the centre of the hand to the control under its finger. */
    private static final int FINGER_DX = -73;
    private static final int FINGER_DY = 88;
    private static final int TARGET_RADIUS = 8;

    private static final int PRICE_HALF_WIDTH = 60;
    private static final int PRICE_HALF_HEIGHT = 24;
    private static final double MIN_PRICE_YELLOW = 0.10;

    public static Optional<GuideHand> find(RawImageData frame) {
        if (frame == null) {
            return Optional.empty();
        }
        ImageSearchResultData hand = locate(frame, TemplatesEnum.SKIP_TUTORIAL_HAND);
        ImageSearchResultData mirrored = locate(frame, TemplatesEnum.SKIP_TUTORIAL_HAND_MIRROR);
        if (!hand.isFound() && !mirrored.isFound()) {
            return Optional.empty();
        }
        boolean useMirror = !hand.isFound()
                || mirrored.isFound() && mirrored.getMatchScore() > hand.getMatchScore();
        ImageSearchResultData match = useMirror ? mirrored : hand;
        BufferedImage image = ImageConverter.toBufferedImage(frame);
        int x = Math.clamp(match.getPoint().getX() + (useMirror ? -FINGER_DX : FINGER_DX),
                TARGET_RADIUS, image.getWidth() - 1 - TARGET_RADIUS);
        int y = Math.clamp(match.getPoint().getY() + FINGER_DY,
                TARGET_RADIUS, image.getHeight() - 1 - TARGET_RADIUS);
        AreaData target = AreaData.of(x - TARGET_RADIUS, y - TARGET_RADIUS, x + TARGET_RADIUS, y + TARGET_RADIUS);
        return Optional.of(new GuideHand(match.getMatchScore(), target, isPaid(image, x, y)));
    }

    private static ImageSearchResultData locate(RawImageData frame, TemplatesEnum template) {
        return OpenCvPatternLocator.locatePattern(
                frame, template.getTemplate(), SCREEN_TOP_LEFT, SCREEN_BOTTOM_RIGHT, THRESHOLD);
    }

    private static boolean isPaid(BufferedImage image, int x, int y) {
        int left = Math.max(0, x - PRICE_HALF_WIDTH);
        int top = Math.max(0, y - PRICE_HALF_HEIGHT);
        int right = Math.min(image.getWidth() - 1, x + PRICE_HALF_WIDTH);
        int bottom = Math.min(image.getHeight() - 1, y + PRICE_HALF_HEIGHT);
        int yellow = PixelStats.count(image, AreaData.of(left, top, right, bottom), GuideHand::isPriceYellow);
        return yellow >= MIN_PRICE_YELLOW * (right - left + 1) * (bottom - top + 1);
    }

    private static boolean isPriceYellow(int rgb) {
        int green = rgb >> 8 & 0xff;
        return (rgb >> 16 & 0xff) > 225 && green > 150 && green < 215 && (rgb & 0xff) < 70;
    }
}
