package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.FurnacePanelDetector.Matcher;
import dev.frostguard.tasks.city.CityUpgradeAction.Decision;
import dev.frostguard.tasks.city.CityUpgradeAction.State;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class CityUpgradeActionTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @ParameterizedTest
    @CsvSource({
            "city-upgrade-action-20261109.png, 359, 883",
            "building-menu-three-covered-upgrade-20261225.png, 359, 883",
            "storehouse-upgrade-radial-hand-20261214.png, 418, 880",
            "building-menu-two-covered-upgrade-20261217.png, 418, 880",
            "building-menu-two-upgrade-20261221.png, 418, 880",
            "war-academy-upgrade-radial-hand-20261214.png, 301, 880",
            "building-menu-four-upgrade-20261213.png, 301, 880"
    })
    void tapsUpgradeBesideDetailsEvenUnderTheGuideHand(String fixture, int x, int y) throws IOException {
        Decision decision = inspect(fixture);

        assertEquals(State.UPGRADE, decision.state(), decision.evidence());
        PointData tap = decision.upgrade();
        assertTrue(Math.abs(tap.getX() - x) <= 2 && Math.abs(tap.getY() - y) <= 2, decision.evidence());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "lancer-camp-training-busy-20260928.png",
            "heal-research-center-busy-radial-20261217.png",
            "heal-infirmary-busy-long-countdown-20261217.png",
            "building-menu-three-busy-20261223.png",
            "building-menu-busy-one-day-20261227.png"
    })
    void treatsAFinishButtonAsBusy(String fixture) throws IOException {
        Decision decision = inspect(fixture);

        assertEquals(State.BUSY, decision.state(), decision.evidence());
        assertNull(decision.upgrade());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "building-menu-research-hand-20261218.png",
            "building-menu-heal-20261227.png"
    })
    void leavesOtherActionsUntapped(String fixture) throws IOException {
        Decision decision = inspect(fixture);

        assertEquals(State.OTHER, decision.state(), decision.evidence());
        assertNull(decision.upgrade());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "furnace-detail-upgrade-20260927.png",
            "city-upgrade-marker-20261109.png",
            "building-queue-still-open-20261214.png"
    })
    void ignoresScreensWithoutTheMenu(String fixture) throws IOException {
        Decision decision = inspect(fixture);

        assertEquals(State.NO_MENU, decision.state(), decision.evidence());
    }

    @Test
    void recognizesAQueueMenuThatStayedOpen() throws IOException {
        assertTrue(UpgradeBuildingsRoutine.showsQueueMenu(matcher(bytes("building-queue-still-open-20261214.png"))));
        assertTrue(UpgradeBuildingsRoutine.showsQueueMenu(matcher(bytes("building-queue-idle-20261110.png"))));
        assertFalse(UpgradeBuildingsRoutine.showsQueueMenu(matcher(bytes("city-upgrade-marker-20261109.png"))));
        assertFalse(UpgradeBuildingsRoutine.showsQueueMenu(matcher(bytes("city-upgrade-action-20261109.png"))));
    }

    private static Decision inspect(String fixture) throws IOException {
        byte[] encoded = bytes(fixture);
        BufferedImage frame = ImageIO.read(new ByteArrayInputStream(encoded));
        return CityUpgradeAction.inspect(matcher(encoded), frame);
    }

    private static Matcher matcher(byte[] encoded) {
        return (template, area, threshold) -> OpenCvPatternLocator.locatePattern(
                encoded, template, area.topLeft(), area.bottomRight(), threshold);
    }

    private static byte[] bytes(String fixture) throws IOException {
        try (InputStream stream = CityUpgradeActionTest.class.getResourceAsStream("/city/" + fixture)) {
            return Objects.requireNonNull(stream, fixture).readAllBytes();
        }
    }
}
