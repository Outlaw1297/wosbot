package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.function.BiFunction;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * 17 Dec 2026 frames, HUD and news ticker redacted. A selected, healing Infirmary
 * was reported as "could not confirm a Heal control" and retried every five
 * minutes, because one OCR pass over the whole radial read nothing and the
 * countdown band stopped above the progress bar.
 */
class HealInfirmaryBusyFrameTest {

    private static final String BUSY_RADIAL = "/city/heal-infirmary-busy-radial-20261217.png";
    private static final String BUSY_LONG_COUNTDOWN = "/city/heal-infirmary-busy-long-countdown-20261217.png";
    private static final String RESEARCH_CENTER_RADIAL = "/city/heal-research-center-busy-radial-20261217.png";
    private static final String IDLE_HEAL_PANEL = "/city/heal-infirmary-panel-20261209.png";
    private static final String UPGRADING = "/city/heal-infirmary-upgrading-20261227.png";
    private static final String HEAL_INJURED_PANEL = "/city/heal-injured-panel-20261228.png";
    private static final String AFTER_CONFIRM = "/city/heal-after-confirm-20261228.png";
    private static final int HEAL_INTERVAL_MINUTES = 60;

    @Test
    void healingInfirmaryWaitsForItsCountdownInsteadOfRetrying() throws IOException {
        BiFunction<AreaData, OcrSettingsData, String> ocr = reader(BUSY_RADIAL);
        String radial = HealTroopsRoutine.infirmaryRadialText(ocr);
        String countdown = HealTroopsRoutine.busyCountdown(ocr);

        assertTrue(HealTroopsRoutine.isBusyInfirmaryEvidence(radial, countdown),
                () -> "radial='" + radial + "' countdown='" + countdown + "'");
        Duration remaining = TrainingCampBusyRead.fullClock(countdown);
        assertEquals(Duration.ofMinutes(17).plusSeconds(8), remaining);

        MilitaryBuildingSchedule.ScheduleDecision decision =
                MilitaryBuildingSchedule.decideBusy(remaining, HEAL_INTERVAL_MINUTES);
        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 16, 7, 51);
        assertEquals(MilitaryBuildingSchedule.VisitOutcome.BUSY, decision.outcome());
        assertEquals(now.plusMinutes(18).plusSeconds(8), MilitaryBuildingSchedule.nextRun(decision, now));
    }

    @Test
    void readsALongCountdownAcrossTheGreenFillAndBlackTrack() throws IOException {
        BiFunction<AreaData, OcrSettingsData, String> ocr = reader(BUSY_LONG_COUNTDOWN);

        assertTrue(HealTroopsRoutine.isBusyInfirmaryEvidence(HealTroopsRoutine.infirmaryRadialText(ocr), ""));
        assertEquals(Duration.ofHours(7).plusMinutes(11).plusSeconds(26),
                TrainingCampBusyRead.fullClock(HealTroopsRoutine.busyCountdown(ocr)));
    }

    @Test
    void recognizesABusyInfirmaryWhoseTitleTheButtonPresetGarbles() throws IOException {
        BiFunction<AreaData, OcrSettingsData, String> ocr = reader("/city/heal-infirmary-busy-title-20261227.png");
        String radial = HealTroopsRoutine.infirmaryRadialText(ocr);
        String countdown = HealTroopsRoutine.busyCountdown(ocr);

        assertTrue(radial.contains("Infirmary"), () -> "radial='" + radial + "'");
        assertTrue(HealTroopsRoutine.isBusyInfirmaryEvidence(radial, countdown));
        assertEquals(Duration.ofHours(1).plusMinutes(40).plusSeconds(22), TrainingCampBusyRead.fullClock(countdown));
    }

    @Test
    void researchCenterFinishAndSpeedupAreNotABusyInfirmary() throws IOException {
        BiFunction<AreaData, OcrSettingsData, String> ocr = reader(RESEARCH_CENTER_RADIAL);
        String radial = HealTroopsRoutine.infirmaryRadialText(ocr);

        assertTrue(HealTroopsRoutine.isBusyRadialText(radial), () -> "radial='" + radial + "'");
        assertFalse(HealTroopsRoutine.isBusyInfirmaryEvidence(radial, HealTroopsRoutine.busyCountdown(ocr)),
                () -> "radial='" + radial + "'");
    }

    @Test
    void idleHealPanelIsNotBusy() throws IOException {
        BiFunction<AreaData, OcrSettingsData, String> ocr = reader(IDLE_HEAL_PANEL);

        assertFalse(HealTroopsRoutine.isBusyInfirmaryEvidence(
                HealTroopsRoutine.infirmaryRadialText(ocr), HealTroopsRoutine.busyCountdown(ocr)));
    }

    @Test
    void upgradingInfirmaryIsToldApartFromHealingAndStillOffersHeal() throws IOException {
        BiFunction<AreaData, OcrSettingsData, String> ocr = reader(UPGRADING);

        assertTrue(HealTroopsRoutine.isBusyInfirmaryEvidence(
                HealTroopsRoutine.infirmaryRadialText(ocr), HealTroopsRoutine.busyCountdown(ocr)));
        assertEquals(InfirmaryScreen.Progress.UPGRADING, InfirmaryScreen.progress(image(UPGRADING)));
        assertTrue(InfirmaryScreen.isHealLabel(
                ocr.apply(InfirmaryScreen.BUSY_HEAL_CAPTION, LeftMenuTextSettings.WHITE_SETTINGS)));
        assertEquals(InfirmaryScreen.Progress.HEALING, InfirmaryScreen.progress(image(BUSY_RADIAL)));
        assertEquals(InfirmaryScreen.Progress.HEALING, InfirmaryScreen.progress(image(BUSY_LONG_COUNTDOWN)));
        assertEquals(InfirmaryScreen.Progress.NONE, InfirmaryScreen.progress(image(IDLE_HEAL_PANEL)));
    }

    @Test
    void confirmsTheHealInjuredPanelAndItsHealButton() throws IOException {
        BiFunction<AreaData, OcrSettingsData, String> open = reader(HEAL_INJURED_PANEL);
        BiFunction<AreaData, OcrSettingsData, String> closed = reader(AFTER_CONFIRM);

        assertTrue(InfirmaryScreen.isPanelTitle(
                open.apply(InfirmaryScreen.PANEL_TITLE, LeftMenuTextSettings.WHITE_SETTINGS)));
        assertTrue(InfirmaryScreen.isHealLabel(
                open.apply(InfirmaryScreen.CONFIRM_LABEL, LeftMenuTextSettings.WHITE_SETTINGS)));
        assertFalse(InfirmaryScreen.isPanelTitle(
                closed.apply(InfirmaryScreen.PANEL_TITLE, LeftMenuTextSettings.WHITE_SETTINGS)));
        assertFalse(InfirmaryScreen.isHealLabel(
                closed.apply(InfirmaryScreen.CONFIRM_LABEL, LeftMenuTextSettings.WHITE_SETTINGS)));
        assertEquals(InfirmaryScreen.Progress.HEALING, InfirmaryScreen.progress(image(AFTER_CONFIRM)));
    }

    private static BiFunction<AreaData, OcrSettingsData, String> reader(String resource) throws IOException {
        RawImageData frame = rgbaFrame(image(resource));
        return (area, settings) -> {
            try {
                return OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            } catch (OcrException exception) {
                throw new IllegalStateException(exception);
            }
        };
    }

    private static BufferedImage image(String resource) throws IOException {
        try (InputStream stream = HealInfirmaryBusyFrameTest.class.getResourceAsStream(resource)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing test fixture: " + resource));
        }
    }

    private static RawImageData rgbaFrame(BufferedImage image) {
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
