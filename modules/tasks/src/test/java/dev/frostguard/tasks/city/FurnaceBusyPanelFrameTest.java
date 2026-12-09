package dev.frostguard.tasks.city;

import dev.frostguard.engine.helper.FurnacePanelDetector;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FurnaceBusyPanelFrameTest {
    private static final String BUSY = "/city/furnace-detail-busy-upgrading-20261207.png";
    private static final String ENTRY = "/city/furnace-detail-upgrade-20260927.png";

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    @Test
    void recognizesBusyUpgradingPanelWithoutTreatingItAsEntry() throws IOException {
        var evidence = inspect(resource(BUSY));
        assertTrue(evidence.panelVisible(), evidence.toString());
        assertTrue(evidence.busyDetail(), evidence.toString());
        assertFalse(evidence.actionable(), evidence.toString());
        assertTrue(evidence.title().getPoint().getY() <= 580, evidence.toString());
    }

    @Test
    void keepsIdleOrangeEntryActionableAfterTitleRegionExpansion() throws IOException {
        var evidence = inspect(resource(ENTRY));
        assertTrue(evidence.actionable(), evidence.toString());
        assertFalse(evidence.busyDetail(), evidence.toString());
        assertTrue(evidence.title().getPoint().getY() > 650, evidence.toString());
    }

    private static FurnacePanelDetector.Evidence inspect(byte[] frame) {
        return FurnacePanelDetector.inspect((template, area, threshold) ->
                OpenCvPatternLocator.locatePattern(
                        frame, template, area.topLeft(), area.bottomRight(), threshold));
    }

    private static byte[] resource(String path) throws IOException {
        try (var input = Objects.requireNonNull(FurnaceBusyPanelFrameTest.class.getResourceAsStream(path))) {
            return input.readAllBytes();
        }
    }
}
