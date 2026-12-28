package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;

class TrainingPromotionScanTest {

    @Test
    void stepsUpTheBarUntilTheNextTierIsVisible() {
        FakeBar bar = new FakeBar(1);

        TrainingTierBarReader.Card card = TrainingPromotionScan.reveal(bar, 6);

        assertEquals(6, card.tier());
        assertEquals(1, bar.steps);
    }

    @Test
    void retriesAStepThatDidNotMoveTheBar() {
        FakeBar bar = new FakeBar(1);
        bar.stalls = 1;

        assertEquals(6, TrainingPromotionScan.reveal(bar, 6).tier());
        assertEquals(2, bar.steps);
    }

    @Test
    void returnsToTheLowerEndWhenTheResetWasMissed() {
        FakeBar bar = new FakeBar(8);

        assertEquals(1, TrainingPromotionScan.reveal(bar, 1).tier());
        assertEquals(1, bar.resets);
    }

    @Test
    void givesUpAfterBoundedSteps() {
        FakeBar bar = new FakeBar(1);
        bar.stalls = 10;

        assertNull(TrainingPromotionScan.reveal(bar, 6));
        assertEquals(TrainingPromotionScan.MAX_STEPS, bar.steps);
    }

    @Test
    void rejectsAReselectionPageBelowTheConfirmedTier() {
        assertFalse(TrainingRoutine.reachesKnownTier(page(1), 10));
        assertTrue(TrainingRoutine.reachesKnownTier(page(8), 10));
        assertTrue(TrainingRoutine.reachesKnownTier(page(1), 1));
    }

    private static TrainingTierBarReader.Reading page(int lowest) {
        List<TrainingTierBarReader.Card> cards = new ArrayList<>();
        for (int tier = lowest + 4; tier >= lowest; tier--) {
            ImageSearchResultData match = new ImageSearchResultData(true, new PointData(80 + (tier - lowest) * 135, 690), 99);
            cards.add(new TrainingTierBarReader.Card(tier, TemplatesEnum.valueOf("TRAINING_INFANTRY_T" + tier), match));
        }
        return new TrainingTierBarReader.Reading(cards, 0, 0);
    }

    private static final class FakeBar implements TrainingPromotionScan.TierBar {
        private int lowest;
        private int steps;
        private int resets;
        private int stalls;

        private FakeBar(int lowest) {
            this.lowest = lowest;
        }

        @Override
        public TrainingTierBarReader.Reading read() {
            return page(lowest);
        }

        @Override
        public void stepTowardHigherTiers() {
            steps++;
            if (stalls > 0) {
                stalls--;
            } else {
                lowest++;
            }
        }

        @Override
        public void resetToLowerEnd() {
            resets++;
            lowest = 1;
        }
    }
}
