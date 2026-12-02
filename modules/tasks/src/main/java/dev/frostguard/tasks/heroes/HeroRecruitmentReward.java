package dev.frostguard.tasks.heroes;

import dev.frostguard.api.domain.AreaData;
import java.awt.image.BufferedImage;

/**
 * After a free recruit, the chest animation gives way to a rewards overlay.
 * That overlay keeps an orange Recruit once button and, under it, "Tap anywhere
 * to exit". The timer is on the recruitment screen behind the overlay. The
 * 11 Nov 2026 rewards frame places Recruit once at (215, 1049)-(504, 1120).
 * "Tap anywhere to exit" is the light text at about y=1154-1170. The snow
 * between the button and that text does not close the overlay.
 */
final class HeroRecruitmentReward {

    static final AreaData RECRUIT_ONCE = AreaData.of(215, 1049, 504, 1120);
    /** Empty margin. A tap on the exit line or the epic timer does not close the overlay. */
    static final AreaData DISMISS = AreaData.of(20, 470, 90, 540);
    /** The measured button is thousands of orange pixels. The chest animation has none here. */
    static final int MIN_ORANGE_PIXELS = 400;

    private HeroRecruitmentReward() {
    }

    static boolean overlayVisible(BufferedImage image) {
        return orangePixels(image) >= MIN_ORANGE_PIXELS;
    }

    static int orangePixels(BufferedImage image) {
        if (image == null) {
            return 0;
        }
        int x0 = Math.max(0, RECRUIT_ONCE.topLeft().getX());
        int y0 = Math.max(0, RECRUIT_ONCE.topLeft().getY());
        int x1 = Math.min(RECRUIT_ONCE.bottomRight().getX(), image.getWidth());
        int y1 = Math.min(RECRUIT_ONCE.bottomRight().getY(), image.getHeight());
        int orange = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int rgb = image.getRGB(x, y);
                if (isRewardOrange((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff)) {
                    orange++;
                }
            }
        }
        return orange;
    }

    static boolean isRewardOrange(int red, int green, int blue) {
        return red > 210 && green > 100 && green < 200 && blue < 90 && red > green + 50;
    }

    static boolean dismissesWithoutRecruiting() {
        return DISMISS.bottomRight().getY() < RECRUIT_ONCE.topLeft().getY() - 200;
    }
}
