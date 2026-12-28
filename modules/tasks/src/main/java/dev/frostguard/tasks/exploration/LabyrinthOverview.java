package dev.frostguard.tasks.exploration;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.color.ColorComponents;

import java.awt.image.BufferedImage;
import java.util.Comparator;

/**
 * The Daily sidebar opens The Labyrinth overview. The dungeon that can be
 * entered is the one with the saturated purple nameplate; locked dungeons use
 * a grey "Opens in" label, and the map text is not readable by OCR.
 *
 * <p>On the 2026-11-09 720x1280 overview the active plate measured
 * (366,303)-(557,370), about 8,900 pixels, center (461,336). Its fill is near
 * red 120, green 73, blue 233. The same frame has no other pixels in that
 * range inside the map band.
 *
 * <p>Raid rewards cover the stage with a green Claim button above the stage
 * Raid button. Claim fill sampled from the operator frame is near red 37,
 * green 183, blue 85. The stage Raid button uses the same green, so the claim
 * is the wide green button whose center sits above that bottom button.
 */
public final class LabyrinthOverview {

    // Gaia Heart's plate reaches about y=1099; the reward icons begin just below y=1105.
    private static final AreaData MAP_BAND = new AreaData(new PointData(0, 150), new PointData(719, 1105));
    private static final int MIN_BANNER_PIXELS = 2_000;
    private static final int MIN_BANNER_WIDTH = 140;
    private static final int MAX_BANNER_WIDTH = 280;
    private static final int MIN_BANNER_HEIGHT = 40;
    private static final int MAX_BANNER_HEIGHT = 100;

    private static final int CLAIM_MIN_CENTER_Y = 700;
    private static final int CLAIM_MAX_CENTER_Y = 1050;
    private static final int MIN_CLAIM_PIXELS = 1_500;
    private static final int MIN_CLAIM_WIDTH = 150;
    private static final int MIN_CLAIM_HEIGHT = 36;
    private static final int MAX_CLAIM_HEIGHT = 100;

    private LabyrinthOverview() {
    }

    /** Center of the active dungeon nameplate, or null when the overview is not showing one. */
    public static PointData activeDungeon(BufferedImage frame) {
        return openBanners(frame).stream()
                .max(Comparator.comparingInt(ColorComponents.Component::pixelCount))
                .map(ColorComponents.Component::center)
                .orElse(null);
    }

    /** Every open dungeon nameplate. Locked areas use a grey Opens-in label and are not included. */
    public static java.util.List<PointData> openDungeons(BufferedImage frame) {
        return openBanners(frame).stream()
                .map(ColorComponents.Component::center)
                .sorted(Comparator.comparingInt(PointData::getY).thenComparingInt(PointData::getX))
                .toList();
    }

    private static java.util.List<ColorComponents.Component> openBanners(BufferedImage frame) {
        if (frame == null) {
            return java.util.List.of();
        }
        return ColorComponents.find(frame, MAP_BAND, LabyrinthOverview::isActiveBanner, MIN_BANNER_PIXELS)
                .stream()
                .filter(LabyrinthOverview::isBannerSized)
                .toList();
    }

    /** Center of the raid-rewards Claim button, or null when that dialog is not showing. */
    public static PointData raidRewardClaim(BufferedImage frame) {
        AreaData search = new AreaData(new PointData(0, 0),
                new PointData(frame.getWidth() - 1, frame.getHeight() - 1));
        return ColorComponents.find(frame, search, LabyrinthOverview::isClaimGreen, MIN_CLAIM_PIXELS)
                .stream()
                .filter(LabyrinthOverview::isClaimButton)
                .max(Comparator.comparingInt(ColorComponents.Component::pixelCount))
                .map(ColorComponents.Component::center)
                .orElse(null);
    }

    private static boolean isBannerSized(ColorComponents.Component component) {
        int width = component.bounds().bottomRight().getX() - component.bounds().topLeft().getX() + 1;
        int height = component.bounds().bottomRight().getY() - component.bounds().topLeft().getY() + 1;
        return width >= MIN_BANNER_WIDTH && width <= MAX_BANNER_WIDTH
                && height >= MIN_BANNER_HEIGHT && height <= MAX_BANNER_HEIGHT;
    }

    private static boolean isClaimButton(ColorComponents.Component component) {
        int width = component.bounds().bottomRight().getX() - component.bounds().topLeft().getX() + 1;
        int height = component.bounds().bottomRight().getY() - component.bounds().topLeft().getY() + 1;
        int centerY = component.center().getY();
        return width >= MIN_CLAIM_WIDTH
                && height >= MIN_CLAIM_HEIGHT
                && height <= MAX_CLAIM_HEIGHT
                && centerY >= CLAIM_MIN_CENTER_Y
                && centerY <= CLAIM_MAX_CENTER_Y;
    }

    static boolean isActiveBanner(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return blue > 180
                && red > 80
                && red < 170
                && green < 110
                && blue - red > 50
                && blue - green > 90;
    }

    static boolean isClaimGreen(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return green > 150
                && red < 120
                && blue < 160
                && green - red > 70
                && green - blue > 40;
    }
}
