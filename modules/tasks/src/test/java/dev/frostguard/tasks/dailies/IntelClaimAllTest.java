package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class IntelClaimAllTest {

    @Test
    void stopsAfterTheFirstTapClearsClaimAll() {
        FakeIntel intel = new FakeIntel(3, 1, true);

        assertEquals(3, IntelClaimAll.collect(intel));
        assertEquals(1, intel.taps);
        assertEquals(0, intel.individualRounds);
        assertEquals(List.of(), intel.warnings);
    }

    @Test
    void tapsClaimAllAgainWhenItStaysGreen() {
        FakeIntel intel = new FakeIntel(1, 2, true);

        assertEquals(1, IntelClaimAll.collect(intel));
        assertEquals(2, intel.taps);
        assertEquals(0, intel.individualRounds);
        assertEquals(List.of(), intel.warnings);
    }

    @Test
    void collectsMarkersIndividuallyWithoutWarningWhenThatClearsClaimAll() {
        FakeIntel intel = new FakeIntel(1, Integer.MAX_VALUE, true);

        assertEquals(1, IntelClaimAll.collect(intel));
        assertEquals(IntelClaimAll.MAX_TAPS, intel.taps);
        assertEquals(1, intel.individualRounds);
        assertEquals(List.of(), intel.warnings);
    }

    @Test
    void warnsOnlyWhenClaimAllRemainsGreenAfterTheFallback() {
        FakeIntel intel = new FakeIntel(1, Integer.MAX_VALUE, false);

        assertEquals(0, IntelClaimAll.collect(intel));
        assertEquals(1, intel.warnings.size());
    }

    private static final class FakeIntel implements IntelClaimAll.Host {
        private int markers;
        private final int clearingTap;
        private final boolean individualClears;
        private int taps;
        private int individualRounds;
        private final List<String> warnings = new ArrayList<>();

        private FakeIntel(int markers, int clearingTap, boolean individualClears) {
            this.markers = markers;
            this.clearingTap = clearingTap;
            this.individualClears = individualClears;
        }

        @Override
        public int completedMarkers() {
            return markers;
        }

        @Override
        public void tapClaimAll() {
            taps++;
            if (taps >= clearingTap) {
                markers = 0;
            }
        }

        @Override
        public boolean claimAllActive() {
            return markers > 0;
        }

        @Override
        public int claimIndividually() {
            individualRounds++;
            if (!individualClears) {
                return 0;
            }
            int claimed = markers;
            markers = 0;
            return claimed;
        }

        @Override
        public void info(String message) {
        }

        @Override
        public void warn(String message) {
            warnings.add(message);
        }
    }
}
