package dev.frostguard.vision.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;

class ResilientOcrExecutorTest {

    private static final AreaData AREA = AreaData.of(0, 0, 10, 10);

    @Test
    void agreedRecognitionWaitsOutATransientValueThatStillParses() {
        ScriptedText text = new ScriptedText("900", "20000", "20000");

        assertEquals(20000, agreed(text, 5, value -> true));
        assertEquals(0, text.remaining());
    }

    @Test
    void agreedRecognitionRejectsAnImplausibleValueEvenWhenItRepeats() {
        ScriptedText text = new ScriptedText("900", "900", "900", "20000", "20000");

        assertEquals(20000, agreed(text, 5, value -> value >= 10000));
    }

    @Test
    void agreedRecognitionResetsThePairAfterAnUnreadableAttempt() {
        ScriptedText text = new ScriptedText("20000", "", "20000", "20000");

        assertEquals(20000, agreed(text, 4, value -> true));
        assertEquals(0, text.remaining());
    }

    @Test
    void agreedRecognitionReturnsNullWhenNoTwoConsecutiveReadsAgree() {
        ScriptedText text = new ScriptedText("900", "20000", "900", "20000");

        assertNull(agreed(text, 4, value -> true));
    }

    @Test
    void agreedRecognitionNeverAcceptsASingleRead() {
        assertNull(agreed(new ScriptedText("20000"), 1, value -> true));
    }

    private static Integer agreed(ScriptedText text, int maxAttempts,
                                  Predicate<Integer> plausible) {
        return new ResilientOcrExecutor<Integer>(text).attemptAgreedRecognition(AREA, maxAttempts, 0L, null,
                raw -> raw.matches("\\d+"), Integer::valueOf, plausible);
    }

    private static final class ScriptedText implements ResilientOcrExecutor.TextExtractor {
        private final Deque<String> reads;

        ScriptedText(String... reads) {
            this.reads = new ArrayDeque<>(List.of(reads));
        }

        @Override
        public String extractText(OcrSettingsData config,
                                  PointData topLeft,
                                  PointData bottomRight) {
            return reads.isEmpty() ? "" : reads.removeFirst();
        }

        int remaining() {
            return reads.size();
        }
    }
}
