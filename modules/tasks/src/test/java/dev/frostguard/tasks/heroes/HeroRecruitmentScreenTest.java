package dev.frostguard.tasks.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class HeroRecruitmentScreenTest {

    @Test
    void recognizesTheRecruitmentScreenByLayoutAndByTitles() throws IOException {
        BufferedImage image = image("recruitment-screen-20261218");

        assertTrue(HeroRecruitmentScreen.hasPanelLayout(image));
        assertTrue(HeroRecruitmentScreen.hasPanelTitles(raw(image)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "recruitment-rewards-20261217",
            "recruitment-points-chest-rewards-20261218",
            "recruitment-hero-reveal-20261218",
            "recruitment-chest-animation-20261111"
    })
    void rejectsTheScreensThatCoverRecruitment(String name) throws IOException {
        assertFalse(HeroRecruitmentScreen.isVisible(raw(image(name))));
    }

    @Test
    void findsTheFreeButtonOnlyOnTheAdvancedPanel() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another saved-frame test may already have loaded OpenCV in this JVM.
        }
        RawImageData frame = raw(image("recruitment-screen-20261218"));
        String free = TemplatesEnum.HERO_RECRUIT_CLAIM.getTemplate();

        assertTrue(OpenCvPatternLocator.locatePattern(frame, free, new PointData(40, 800),
                new PointData(340, 900), 95).isFound());
        assertFalse(OpenCvPatternLocator.locatePattern(frame, free, new PointData(40, 1160),
                new PointData(340, 1255), 95).isFound());
    }

    @Test
    void acceptsOnlyCompleteCountdowns() {
        assertEquals(Duration.ofHours(16).plusMinutes(52).plusSeconds(24),
                HeroRecruitmentScreen.parseCountdown("165224"));
        assertEquals(Duration.ofDays(1).plusHours(5).plusMinutes(53).plusSeconds(8),
                HeroRecruitmentScreen.parseCountdown("1d055308"));
        assertNull(HeroRecruitmentScreen.parseCountdown("4"));
        assertNull(HeroRecruitmentScreen.parseCountdown("d2"));
        assertNull(HeroRecruitmentScreen.parseCountdown("126099"));
        assertNull(HeroRecruitmentScreen.parseCountdown(""));
        assertNull(HeroRecruitmentScreen.parseCountdown(null));
    }

    private static BufferedImage image(String name) throws IOException {
        String path = "/heroes/" + name + ".png";
        try (InputStream stream = HeroRecruitmentScreenTest.class.getResourceAsStream(path)) {
            return ImageIO.read(Objects.requireNonNull(stream, path));
        }
    }

    private static RawImageData raw(BufferedImage image) {
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) ((rgb >> 16) & 0xFF);
                rgba[offset++] = (byte) ((rgb >> 8) & 0xFF);
                rgba[offset++] = (byte) (rgb & 0xFF);
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }
}
