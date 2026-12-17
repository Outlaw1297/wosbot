package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Queue timer reads with the routine's bands, settings and acceptance check.
 * The 13 Dec 2026 frame has the digits at y=1044-1058; the 17 Dec frame has
 * them at y=1040-1054, where the previous band clipped every digit and the
 * routine retried every five minutes. Idle frames hold stray glyphs that the
 * general duration parser would accept as seconds.
 */
class JourneyOfLightQueueTimerFrameTest {

    private static final String RUNNING_13_DEC = "/events/journey-of-light-queues-running-20261213.png";
    private static final String RUNNING_17_DEC = "/events/journey-of-light-queues-running-raised-20261217.png";

    @Test
    void readsEveryRunningQueueOnTheThirteenDecemberFrame() throws IOException, OcrException {
        assertEquals(Arrays.asList("07:19:36", "07:19:36", "07:19:36", "07:19:36"), queueTimers(RUNNING_13_DEC));
    }

    @Test
    void readsRaisedQueueTimersOnTheSeventeenDecemberFrame() throws IOException, OcrException {
        assertEquals(Arrays.asList("05:50:19", "05:50:19", "05:50:19", null), queueTimers(RUNNING_17_DEC));
    }

    @Test
    void idleTilesYieldNoQueueTimer() throws IOException, OcrException {
        List<String> none = Arrays.asList(null, null, null, null);
        assertEquals(none, queueTimers("/events/journey-of-light-queues-claim-ready-20261214.png"));
        assertEquals(none, queueTimers("/events/journey-of-light-queues-dispatch-ready-20261214.png"));
        assertEquals(none, queueTimers("/events/journey-of-light-queues-employ-available-20261213.png"));
    }

    @Test
    void seventeenDecemberReadsScheduleTheNextVisitAtTheEarliestCompletion() throws IOException, OcrException {
        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 15, 31, 28);
        List<LocalDateTime> queueTimes = new ArrayList<>();
        for (String timer : queueTimers(RUNNING_17_DEC)) {
            if (timer != null) {
                queueTimes.add(now.plus(GameTimeUtils.parseDuration(timer)));
            }
        }

        JourneyofLightRoutine.QueueSchedule schedule = JourneyofLightRoutine.resolveQueueSchedule(now, queueTimes);

        assertFalse(schedule.incomplete());
        assertEquals(now.plus(Duration.ofHours(5).plusMinutes(50).plusSeconds(19)), schedule.nextCheck());
    }

    /** Mirrors readQueueTimer: plain read first, then the isolated read, each accepted only as HH:MM:SS. */
    private static List<String> queueTimers(String resource) throws IOException, OcrException {
        RawImageData frame = rgbaFrame(image(resource));
        List<String> timers = new ArrayList<>();
        for (JourneyOfLightLayout.QueueSlot slot : JourneyOfLightLayout.queueSlots()) {
            String timer = acceptedRead(frame, slot, JourneyofLightRoutine.QUEUE_TIMER_FALLBACK_SETTINGS);
            if (timer == null) {
                timer = acceptedRead(frame, slot, JourneyofLightRoutine.QUEUE_TIMER_SETTINGS);
            }
            timers.add(timer);
        }
        return timers;
    }

    private static String acceptedRead(RawImageData frame, JourneyOfLightLayout.QueueSlot slot,
            OcrSettingsData settings) throws OcrException {
        String text = OcrEngine.recognizeText(frame, slot.timerBand().topLeft(), slot.timerBand().bottomRight(), settings);
        return JourneyOfLightLayout.isQueueTimer(text) ? text.trim() : null;
    }

    private static BufferedImage image(String resource) throws IOException {
        try (InputStream stream = JourneyOfLightQueueTimerFrameTest.class.getResourceAsStream(resource)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing fixture " + resource));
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
