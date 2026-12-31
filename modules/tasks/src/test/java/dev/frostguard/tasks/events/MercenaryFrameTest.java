package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.ocr.OcrEngine;

/** Redacted Mercenary Prestige frames from December 2026. */
class MercenaryFrameTest {

    @ParameterizedTest
    @CsvSource({
            "coming-soon-174806, PT17H48M6S", "coming-soon-171945, PT17H19M45S",
            "coming-soon-153240, PT15H32M40S", "coming-soon-145940, PT14H59M40S",
            "coming-soon-132436, PT13H24M36S"
    })
    void readsWhenAnAnnouncedEventStarts(String frame, Duration expected) throws Exception {
        String label = text(frame, EventStartCountdown.LABEL_AREA, EventStartCountdown.LABEL_TEXT);
        String timer = text(frame, EventStartCountdown.TIMER_AREA, EventStartCountdown.TIMER_TEXT);

        assertTrue(EventStartCountdown.isLabel(label), () -> "Read: " + label);
        assertTrue(EventStartCountdown.isTimer(timer), () -> "Read: " + timer);
        assertEquals(expected, EventStartCountdown.parse(timer));
    }

    @ParameterizedTest
    @ValueSource(strings = {"174806", "17:48", "7:4806", "45d 10:00:00", "", "soon"})
    void rejectsIncompleteTimers(String text) {
        assertFalse(EventStartCountdown.isTimer(text));
    }

    @Test
    void doesNotTreatTheTimeLeftInARunningEventAsAStart() {
        assertFalse(EventStartCountdown.isLabel("Event ends in"));
        assertFalse(EventStartCountdown.isLabel(null));
    }

    @Test
    void recognizesACompletedChallenge() throws Exception {
        String done = text("completed-20261228", MercenaryCompletion.AREA, MercenaryCompletion.TEXT);
        String selection = text("difficulty-selection-20261226", MercenaryCompletion.AREA, MercenaryCompletion.TEXT);

        assertTrue(MercenaryCompletion.isCompleted(done), () -> "Read: " + done);
        assertFalse(MercenaryCompletion.isCompleted(selection), () -> "Read: " + selection);
    }

    private static String text(String frame, AreaData area, OcrSettingsData settings) throws Exception {
        return OcrEngine.recognizeText(raw(frame), area.topLeft(), area.bottomRight(), settings);
    }

    private static RawImageData raw(String frame) throws IOException {
        BufferedImage image;
        try (InputStream stream = MercenaryFrameTest.class
                .getResourceAsStream("/events/mercenary/" + frame + ".png")) {
            image = ImageIO.read(Objects.requireNonNull(stream, frame));
        }
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        for (int i = 0; i < rgba.length / 4; i++) {
            int rgb = image.getRGB(i % image.getWidth(), i / image.getWidth());
            rgba[i * 4] = (byte) (rgb >> 16);
            rgba[i * 4 + 1] = (byte) (rgb >> 8);
            rgba[i * 4 + 2] = (byte) rgb;
            rgba[i * 4 + 3] = (byte) 0xFF;
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }
}
