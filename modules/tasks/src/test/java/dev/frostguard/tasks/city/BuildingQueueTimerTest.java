package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.ocr.OcrEngine;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class BuildingQueueTimerTest {

    // Redacted live frame, 15 Dec 2026: Queue 1 17:52:44, Queue 2 1d 10:23:23.
    private static final String FIXTURE = "/city/building-queue-day-timer-20261215.png";
    private static final PointData QUEUE_1_TOP_LEFT = new PointData(95, 370);
    private static final PointData QUEUE_1_BOTTOM_RIGHT = new PointData(358, 407);
    private static final PointData QUEUE_2_TOP_LEFT = new PointData(95, 443);
    private static final PointData QUEUE_2_BOTTOM_RIGHT = new PointData(358, 480);

    private static final Duration QUEUE_1 = Duration.ofHours(17).plusMinutes(52).plusSeconds(44);
    private static final Duration QUEUE_2 = Duration.ofDays(1).plusHours(10).plusMinutes(23).plusSeconds(23);

    @Test
    void readsBothQueuesIncludingTheDayCountFromTheSavedFrame() throws Exception {
        RawImageData frame = frame();

        assertEquals(QUEUE_1, BuildingQueueTimer.parse(read(frame, QUEUE_1_TOP_LEFT, QUEUE_1_BOTTOM_RIGHT)));
        assertEquals(QUEUE_2, BuildingQueueTimer.parse(read(frame, QUEUE_2_TOP_LEFT, QUEUE_2_BOTTOM_RIGHT)));
    }

    @Test
    void oldDigitsOnlyReadDropsTheDayCountAndIsRejected() throws Exception {
        String old = OcrEngine.recognizeText(frame(), QUEUE_2_TOP_LEFT, QUEUE_2_BOTTOM_RIGHT,
                LeftMenuTextSettings.WHITE_NUMBERS);

        assertEquals("d102323", old);
        assertNull(BuildingQueueTimer.parse(old));
    }

    @Test
    void dayMarkerWithoutADayCountIsNotAClock() {
        assertNull(BuildingQueueTimer.parse("d102323"));
        assertNull(BuildingQueueTimer.parse("d10:23:23"));
    }

    @Test
    void restoresOneMissingColon() {
        assertEquals(Duration.ofDays(9).plusHours(1).plusMinutes(42).plusSeconds(49),
                BuildingQueueTimer.parse("9d0142:49"));
        assertEquals(Duration.ofDays(1).plusHours(2).plusMinutes(48).plusSeconds(45),
                BuildingQueueTimer.parse("1d 0248:45"));
        assertEquals(QUEUE_2, BuildingQueueTimer.parse("Id10:2323"));
        assertEquals(QUEUE_1, BuildingQueueTimer.parse("1752:44"));
    }

    @Test
    void readsTheSavedDayTimerWhoseColonWasLost() throws Exception {
        RawImageData frame = frame("/city/building-queue-day-timer-missing-colon-20261228.png");

        assertEquals(Duration.ofDays(9).plusHours(1).plusMinutes(42).plusSeconds(49),
                BuildingQueueTimer.parse(read(frame, QUEUE_1_TOP_LEFT, QUEUE_1_BOTTOM_RIGHT)));
    }

    @Test
    void missingColonStillNeedsAValidClockAndDayCount() {
        assertNull(BuildingQueueTimer.parse("d1023:23"));
        assertNull(BuildingQueueTimer.parse("9d2542:49"));
        assertNull(BuildingQueueTimer.parse("9d0172:49"));
        assertNull(BuildingQueueTimer.parse("9d01:4279"));
        assertNull(BuildingQueueTimer.parse("9d014:249"));
    }

    @Test
    void nonTimerTextIsNotAClock() {
        assertNull(BuildingQueueTimer.parse(null));
        assertNull(BuildingQueueTimer.parse(""));
        assertNull(BuildingQueueTimer.parse("Id"));
        assertNull(BuildingQueueTimer.parse("12"));
    }

    @Test
    void schedulesFromTheTrueShortestQueue() throws Exception {
        RawImageData frame = frame();
        Duration first = BuildingQueueTimer.parse(read(frame, QUEUE_1_TOP_LEFT, QUEUE_1_BOTTOM_RIGHT));
        Duration second = BuildingQueueTimer.parse(read(frame, QUEUE_2_TOP_LEFT, QUEUE_2_BOTTOM_RIGHT));
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 11, 57, 50);

        Duration shortest = first.compareTo(second) <= 0 ? first : second;

        assertEquals(QUEUE_1, shortest);
        // Half of 1072 minutes; the misread Queue 2 (623 min) gave 17:08 instead.
        assertEquals(LocalDateTime.of(2026, 12, 15, 20, 53, 50),
                CityUpgradeSchedule.constructionRetry(now, shortest.toMinutes()));
    }

    private static String read(RawImageData frame, PointData topLeft, PointData bottomRight) throws Exception {
        return OcrEngine.recognizeText(frame, topLeft, bottomRight, LeftMenuTextSettings.WHITE_DAY_DURATION);
    }

    private static RawImageData frame() throws Exception {
        return frame(FIXTURE);
    }

    private static RawImageData frame(String fixture) throws Exception {
        BufferedImage image;
        try (InputStream in = BuildingQueueTimerTest.class.getResourceAsStream(fixture)) {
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
