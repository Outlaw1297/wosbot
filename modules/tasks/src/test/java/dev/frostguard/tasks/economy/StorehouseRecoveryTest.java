package dev.frostguard.tasks.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalInt;

import org.junit.jupiter.api.Test;

class StorehouseRecoveryTest {

    @Test
    void recentersAndRetriesStorehouseSelectionOnce() {
        FakeOpen open = new FakeOpen(true, false, true);
        assertEquals(StorehouseOpenFlow.Result.OPENED, StorehouseOpenFlow.open(open));
        assertEquals(2, open.centers);
        assertEquals(2, open.taps);
    }

    @Test
    void givesUpAfterSecondMissedSelection() {
        FakeOpen open = new FakeOpen(true, false, false);
        assertEquals(StorehouseOpenFlow.Result.STOREHOUSE_MISSING, StorehouseOpenFlow.open(open));
        assertEquals(2, open.taps);
    }

    @Test
    void doesNotTapStorehouseWithoutCenteredResearchCenter() {
        FakeOpen open = new FakeOpen(false);
        assertEquals(StorehouseOpenFlow.Result.RESEARCH_CENTER_MISSING, StorehouseOpenFlow.open(open));
        assertEquals(0, open.taps);
    }

    @Test
    void rereadsTheCountdownWhenTheOverviewPanelOpenedDuringTheRead() {
        var reads = new java.util.ArrayDeque<String>();
        reads.add("");
        reads.add("00:40:12");
        var overview = new java.util.ArrayDeque<>(java.util.List.of(false, true));

        assertEquals("00:40:12", StorehouseCountdown.readUncovered(
                () -> StorehouseCountdown.normalize(reads.removeFirst()), overview::removeFirst));
    }

    @Test
    void doesNotRereadAnUncoveredUnreadableCountdown() {
        var reads = new java.util.concurrent.atomic.AtomicInteger();

        assertNull(StorehouseCountdown.readUncovered(() -> {
            reads.incrementAndGet();
            return null;
        }, () -> false));
        assertEquals(1, reads.get());
    }

    @Test
    void repairsIncompleteCountdownSeparators() {
        assertEquals("00:40:12", StorehouseCountdown.normalize("0040:12"));
        assertEquals("00:19:41", StorehouseCountdown.normalize("00:1941"));
        assertEquals("23:11:51", StorehouseCountdown.normalize(": 23:11:51"));
        assertEquals("00:15:58", StorehouseCountdown.normalize("001558"));
        assertEquals("3d03:53:22", StorehouseCountdown.normalize("3d 03:53:22"));
    }

    @Test
    void rejectsPartialOrMalformedCountdowns() {
        assertNull(StorehouseCountdown.normalize("6"));
        assertNull(StorehouseCountdown.normalize("1405:36:05"));
        assertNull(StorehouseCountdown.normalize("dd"));
        assertNull(StorehouseCountdown.normalize("12:75:00"));
        assertNull(StorehouseCountdown.normalize(null));
    }

    @Test
    void classifiesOnlyCappedStaminaRefusals() {
        assertTrue(StorehouseChestRoutine.isStaminaCapRejection(OptionalInt.of(1_013)));
        assertFalse(StorehouseChestRoutine.isStaminaCapRejection(OptionalInt.of(999)));
        assertFalse(StorehouseChestRoutine.isStaminaCapRejection(OptionalInt.empty()));
    }

    @Test
    void toleratesAFewFailedScanCaptures() {
        assertTrue(StorehouseChestRoutine.isReliableAbsence(5));
        assertFalse(StorehouseChestRoutine.isReliableAbsence(3));
    }

    private static final class FakeOpen implements StorehouseOpenFlow.Actions {
        private final boolean centered;
        private final boolean[] selections;
        private int centers;
        private int taps;

        FakeOpen(boolean centered, boolean... selections) {
            this.centered = centered;
            this.selections = selections;
        }

        @Override
        public boolean centerOnResearchCenter() {
            centers++;
            return centered;
        }

        @Override
        public void tapStorehouse() {
            taps++;
        }

        @Override
        public boolean isStorehouseSelected() {
            return selections[taps - 1];
        }

        @Override
        public void onMiss(int attempt) {
        }
    }
}
