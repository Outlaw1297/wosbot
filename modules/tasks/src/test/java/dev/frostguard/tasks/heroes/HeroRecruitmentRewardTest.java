package dev.frostguard.tasks.heroes;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class HeroRecruitmentRewardTest {

    @Test
    void theRewardsRecruitButtonMeansTheOverlayIsUp() {
        BufferedImage image = screen();
        fill(image, HeroRecruitmentReward.RECRUIT_ONCE, new Color(238, 178, 46));
        assertTrue(HeroRecruitmentReward.orangePixels(image) >= HeroRecruitmentReward.MIN_ORANGE_PIXELS);
        assertTrue(HeroRecruitmentReward.overlayVisible(image));
    }

    @Test
    void theChestAnimationIsNotTheRewardsOverlay() {
        BufferedImage image = screen();
        fill(image, HeroRecruitmentReward.RECRUIT_ONCE, new Color(100, 170, 210));
        assertFalse(HeroRecruitmentReward.overlayVisible(image));
    }

    @Test
    void theLiveRewardsFrameStillShowsTheRecruitButton() throws Exception {
        BufferedImage image = ImageIO.read(getClass().getResource("/heroes/recruitment-reward-exit-20261112.png"));
        assertTrue(HeroRecruitmentReward.overlayVisible(image));
    }

    @Test
    void theDismissTapMissesTheRecruitButtonAndTheEpicTimer() {
        assertTrue(HeroRecruitmentReward.dismissesWithoutRecruiting());
        assertTrue(HeroRecruitmentReward.DISMISS.bottomRight().getY() < 800);
        assertTrue(HeroRecruitmentReward.DISMISS.bottomRight().getX() < 120);
    }

    private static BufferedImage screen() {
        return new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
    }

    private static int lightPixels(BufferedImage image, dev.frostguard.api.domain.AreaData area) {
        int light = 0;
        for (int y = area.topLeft().getY(); y < area.bottomRight().getY(); y++) {
            for (int x = area.topLeft().getX(); x < area.bottomRight().getX(); x++) {
                int rgb = image.getRGB(x, y);
                int red = (rgb >> 16) & 0xff;
                int green = (rgb >> 8) & 0xff;
                int blue = rgb & 0xff;
                if (red > 180 && green > 180 && blue > 180) {
                    light++;
                }
            }
        }
        return light;
    }

    private static void fill(BufferedImage image, dev.frostguard.api.domain.AreaData area, Color color) {
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(
                area.topLeft().getX(),
                area.topLeft().getY(),
                area.bottomRight().getX() - area.topLeft().getX(),
                area.bottomRight().getY() - area.topLeft().getY());
        graphics.dispose();
    }
}
