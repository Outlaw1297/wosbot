package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.WarAcademySpecialSkillEnum;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class FlameTechNamedSkillsFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void findsTheNamedFlameTechSkillsOnSavedTreeFrames() throws Exception {
        assertNamed(frame("flame-tech-infantry-top-20270101.png"),
                FlameTechScreen.Tab.INFANTRY, WarAcademySpecialSkillEnum.INDOMITABLE_WALL.label());
        assertNamed(frame("flame-tech-lancer-top-20270101.png"),
                FlameTechScreen.Tab.LANCER, WarAcademySpecialSkillEnum.MERIDIAN_PHALANX.label());
        assertNamed(frame("flame-tech-marksman-top-20270101.png"),
                FlameTechScreen.Tab.MARKSMAN, WarAcademySpecialSkillEnum.STARFIRE.label());
        assertNamed(frame("flame-tech-infantry-20270101.png"),
                FlameTechScreen.Tab.INFANTRY, WarAcademySpecialSkillEnum.SOLAR_SUPREMACY.label());
        assertNamed(frame("flame-tech-lancer-20270101.png"),
                FlameTechScreen.Tab.LANCER, WarAcademySpecialSkillEnum.SOLAR_SUPREMACY.label());
        assertNamed(frame("flame-tech-marksman-20270101.png"),
                FlameTechScreen.Tab.MARKSMAN, WarAcademySpecialSkillEnum.SOLAR_SUPREMACY.label());
        List<FlameTechScreen.Candidate> marksmanTop = FlameTechScreen.incompleteCandidates(
                frame("flame-tech-marksman-top-20270101.png"), FlameTechScreen.Tab.MARKSMAN);
        assertTrue(marksmanTop.stream().noneMatch(candidate ->
                        WarAcademySpecialSkillEnum.STARFIRE.label().equals(candidate.badgeText())
                                || candidate.badgeText().toUpperCase().contains("MAX")),
                "maxed Starfire " + marksmanTop);
        List<FlameTechScreen.Candidate> marksmanLower = FlameTechScreen.incompleteCandidates(
                frame("flame-tech-marksman-20270101.png"), FlameTechScreen.Tab.MARKSMAN);
        assertTrue(marksmanLower.stream().anyMatch(candidate ->
                        WarAcademySpecialSkillEnum.SOLAR_SUPREMACY.label().equals(candidate.badgeText())
                                || WarAcademyBadgeParser.parse(candidate.badgeText())
                                        .filter(badge -> badge.maximum() == 15 && badge.incomplete())
                                        .isPresent()),
                "Solar Supremacy " + marksmanLower);
    }

    private static void assertNamed(RawImageData frame, FlameTechScreen.Tab tab, String label) {
        List<FlameTechScreen.Candidate> found = FlameTechNamedSkills.visible(frame, tab);
        assertTrue(found.stream().anyMatch(candidate -> label.equals(candidate.badgeText())),
                label + " " + found);
    }

    private static RawImageData frame(String name) throws Exception {
        BufferedImage image = ImageIO.read(Objects.requireNonNull(
                FlameTechNamedSkillsFrameTest.class.getResourceAsStream("/war-academy/" + name), name));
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
