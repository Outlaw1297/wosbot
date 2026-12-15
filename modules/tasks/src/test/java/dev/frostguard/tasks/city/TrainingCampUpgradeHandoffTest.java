package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.ocr.OcrEngine;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class TrainingCampUpgradeHandoffTest {

    // Redacted live frame, 15 Dec 2026 12:37:20: Infantry row reads Upgrading and
    // Building Queue row 2 is "Infantry Camp Upgrading 02:21:18".
    private static final String CAMP_UPGRADING = "/city/training-camp-upgrading-20261215.png";
    // Redacted live frame, 15 Dec 2026 11:57:50: row 2 is "Infantry Camp Upgrading 1d 10:23:23".
    private static final String CAMP_UPGRADING_DAY = "/city/building-queue-day-timer-20261215.png";

    private static final LocalDateTime SEEN_AT = LocalDateTime.of(2026, 12, 15, 12, 37, 20);
    private static final LocalDateTime CITY_UPGRADE_RUN = LocalDateTime.of(2026, 12, 15, 17, 8, 50);
    private static final LocalDateTime LANCER_READY = LocalDateTime.of(2026, 12, 15, 15, 2, 49);

    @Test
    void readsTheInfantryCampCountdownFromItsBuildingQueueRow() throws Exception {
        assertEquals(Duration.ofHours(2).plusMinutes(21).plusSeconds(18), campRemaining(CAMP_UPGRADING, "INFANTRY"));
        assertEquals(Duration.ofDays(1).plusHours(10).plusMinutes(23).plusSeconds(23),
                campRemaining(CAMP_UPGRADING_DAY, "INFANTRY"));
    }

    @Test
    void aCampWithoutABuildingQueueRowHasNoCountdown() throws Exception {
        assertEquals(null, campRemaining(CAMP_UPGRADING, "LANCER"));
        assertEquals(null, campRemaining(CAMP_UPGRADING, "MARKSMAN"));
    }

    @Test
    void onlyARowTitledWithThatCampCounts() {
        assertTrue(CampUpgradeRow.titleNamesCamp("Infantry Camp Upgrading", "INFANTRY"));
        assertFalse(CampUpgradeRow.titleNamesCamp("Infirmary Upgrading", "INFANTRY"));
        assertFalse(CampUpgradeRow.titleNamesCamp("Infantry Camp Upgrading", "LANCER"));
        assertFalse(CampUpgradeRow.titleNamesCamp("Infantry", "INFANTRY"));
        assertFalse(CampUpgradeRow.titleNamesCamp(null, "INFANTRY"));
    }

    @Test
    void campCountdownSetsTheResumeTimeInsteadOfTheNextCityUpgradeRun() {
        LocalDateTime until = TrainingRoutine.buildingUpgradeCooldown(
                SEEN_AT, Duration.ofHours(2).plusMinutes(21).plusSeconds(18), CITY_UPGRADE_RUN);

        // 02:21:18 plus the one-minute settle, not 17:08:50.
        assertEquals(LocalDateTime.of(2026, 12, 15, 14, 59, 38), until);
        assertEquals(until, TrainingRoutine.selectUpgradingWakeup(
                SEEN_AT, List.of(LANCER_READY), CITY_UPGRADE_RUN, until));
    }

    @Test
    void aCampFinishingAfterTheCityUpgradeRunStillWaitsForTheCamp() {
        LocalDateTime until = TrainingRoutine.buildingUpgradeCooldown(
                SEEN_AT, Duration.ofDays(1), CITY_UPGRADE_RUN);

        assertEquals(LocalDateTime.of(2026, 12, 16, 12, 38, 20), until);
    }

    @Test
    void unreadableCampCountdownKeepsTheCityUpgradeFallback() {
        assertEquals(CITY_UPGRADE_RUN, TrainingRoutine.buildingUpgradeCooldown(SEEN_AT, null, CITY_UPGRADE_RUN));
        assertEquals(SEEN_AT.plusMinutes(30), TrainingRoutine.buildingUpgradeCooldown(SEEN_AT, null, null));
        assertEquals(SEEN_AT.plusMinutes(30),
                TrainingRoutine.buildingUpgradeCooldown(SEEN_AT, null, SEEN_AT.plusMinutes(5)));
    }

    private static Duration campRemaining(String fixture, String troop) throws Exception {
        RawImageData frame = frame(fixture);
        for (CampUpgradeRow row : CampUpgradeRow.ROWS) {
            String title = read(frame, row.title(), true);
            if (CampUpgradeRow.titleNamesCamp(title, troop)) {
                return BuildingQueueTimer.parse(read(frame, row.timer(), false));
            }
        }
        return null;
    }

    private static String read(RawImageData frame, AreaData area, boolean title) throws Exception {
        return OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(),
                title ? LeftMenuTextSettings.PALE_BLUE_TITLE : LeftMenuTextSettings.WHITE_DAY_DURATION);
    }

    private static RawImageData frame(String fixture) throws Exception {
        BufferedImage image;
        try (InputStream in = TrainingCampUpgradeHandoffTest.class.getResourceAsStream(fixture)) {
            image = ImageIO.read(new ByteArrayInputStream(in.readAllBytes()));
        }
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] rgba = new byte[width * height * 4];
        int offset = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) (rgb >> 16);
                rgba[offset++] = (byte) (rgb >> 8);
                rgba[offset++] = (byte) rgb;
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, width, height, 32);
    }
}
