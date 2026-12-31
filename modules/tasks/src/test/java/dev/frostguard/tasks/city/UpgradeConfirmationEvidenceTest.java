package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.FurnacePanelDetector.Matcher;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class UpgradeConfirmationEvidenceTest {

    private static final String PREREQUISITE = "upgrade-prerequisite-unmet-20261227.png";
    private static final String READY = "fire-crystal-building-upgrade-ready-20260821.png";
    private static final String COVERED = "furnace-confirm-covered-20261222.png";

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void recognizesAGreyUpgradeBehindAnUnmetPrerequisite() throws IOException {
        Frame frame = new Frame(PREREQUISITE);

        ImageSearchResultData go = UpgradeConfirmationEvidence.unmetPrerequisite(frame.color(), frame.mono(), frame.image);

        assertNotNull(go);
        assertEquals(606, go.getPoint().getX(), 2);
        assertEquals(699, go.getPoint().getY(), 2);
    }

    @Test
    void anEnabledUpgradeIsNeitherDisabledNorBlocked() throws IOException {
        Frame frame = new Frame(READY);
        ImageSearchResultData label = frame.mono().locate(TemplatesEnum.GAME_HOME_SHORTCUTS_UPGRADE_TEXT,
                UpgradeConfirmationEvidence.CONFIRM_SEARCH, UpgradeConfirmationEvidence.DISABLED_LABEL_THRESHOLD);

        assertTrue(label.isFound(), label.toString());
        assertFalse(UpgradeConfirmationEvidence.isDisabled(frame.image, label));
        assertNull(UpgradeConfirmationEvidence.unmetPrerequisite(frame.color(), frame.mono(), frame.image));
    }

    @Test
    void acceptsTheFurnaceConfirmationUnderTheGuideHand() throws IOException {
        Frame frame = new Frame(COVERED);
        ImageSearchResultData plain = frame.color().locate(TemplatesEnum.GAME_HOME_SHORTCUTS_UPGRADE_TEXT,
                UpgradeConfirmationEvidence.CONFIRM_SEARCH, 90);

        assertFalse(plain.isFound(), plain.toString());
        ImageSearchResultData covered = UpgradeConfirmationEvidence.coveredFurnaceConfirm(frame.color(), frame.image);
        assertNotNull(covered);
        assertEquals(538, covered.getPoint().getX(), 2);
        assertEquals(1196, covered.getPoint().getY(), 2);
    }

    @Test
    void otherDialogsAreNotACoveredFurnaceConfirmation() throws IOException {
        for (String fixture : new String[] {READY, PREREQUISITE, "furnace-detail-busy-upgrading-20261207.png"}) {
            Frame frame = new Frame(fixture);
            assertNull(UpgradeConfirmationEvidence.coveredFurnaceConfirm(frame.color(), frame.image), fixture);
        }
    }

    @Test
    void recognizesTheSaleOfferThatFollowsAnUpgrade() throws IOException {
        assertTrue(UpgradeConfirmationEvidence.isSaleOffer(new Frame("upgrade-sale-offer-20261228.png").raw()));
        for (String fixture : new String[] {READY, PREREQUISITE, COVERED}) {
            assertFalse(UpgradeConfirmationEvidence.isSaleOffer(new Frame(fixture).raw()), fixture);
        }
    }

    private static final class Frame {
        private final byte[] encoded;
        private final BufferedImage image;

        private Frame(String fixture) throws IOException {
            try (InputStream stream = UpgradeConfirmationEvidenceTest.class.getResourceAsStream("/city/" + fixture)) {
                encoded = Objects.requireNonNull(stream, fixture).readAllBytes();
            }
            image = ImageIO.read(new ByteArrayInputStream(encoded));
        }

        private RawImageData raw() {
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

        private Matcher color() {
            return (template, area, threshold) -> OpenCvPatternLocator.locatePattern(
                    encoded, template, area.topLeft(), area.bottomRight(), threshold);
        }

        private Matcher mono() {
            return (template, area, threshold) -> OpenCvPatternLocator.locatePatternMono(
                    encoded, template, area.topLeft(), area.bottomRight(), threshold);
        }
    }
}
