package dev.frostguard.tasks.city;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;

import static dev.frostguard.tasks.city.TrainingTierSelector.Outcome.ALL_LOCKED;
import static dev.frostguard.tasks.city.TrainingTierSelector.Outcome.SELECTED;
import static dev.frostguard.tasks.city.TrainingTierSelector.Outcome.SKIPPED_TIERS;
import static dev.frostguard.tasks.city.TrainingTierSelector.Outcome.UNREADABLE;
import static dev.frostguard.tasks.city.TrainingTierSelector.TierState.LOCKED;
import static dev.frostguard.tasks.city.TrainingTierSelector.TierState.UNLOCKED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrainingTierSelectorTest {

    @Test
    void selectsT10WhenTopTierIsLockedInsteadOfFallingToT5() {
        // Live Dec 18-19 logs: every Infantry/Lancer probe from T11 down missed, then T5 was selected.
        FakeBar bar = new FakeBar(Set.of(11), page(7, 11), page(1, 5));

        TrainingTierSelector.Selection selection = TrainingTierSelector.findHighestUnlocked(bar);

        assertEquals(SELECTED, selection.outcome());
        assertEquals(OptionalInt.of(10), selection.tier());
        assertEquals(List.of(11, 10), bar.probed);
        assertEquals(0, bar.steps);
    }

    @Test
    void stepsWithOverlapAndSkipsTiersAlreadyConfirmedLocked() {
        FakeBar bar = new FakeBar(Set.of(11, 10, 9, 8, 7), page(7, 11), page(5, 9));

        TrainingTierSelector.Selection selection = TrainingTierSelector.findHighestUnlocked(bar);

        assertEquals(SELECTED, selection.outcome());
        assertEquals(OptionalInt.of(6), selection.tier());
        assertEquals(List.of(11, 10, 9, 8, 7, 6), bar.probed);
        assertEquals(1, bar.steps);
    }

    @Test
    void refusesToSelectWhenAPageStepSkipsTiers() {
        // The step overshot from T7-T11 to T1-T5: T6 was never seen and may be the highest unlocked tier.
        FakeBar bar = new FakeBar(Set.of(11, 10, 9, 8, 7), page(7, 11), page(1, 5));

        TrainingTierSelector.Selection selection = TrainingTierSelector.findHighestUnlocked(bar);

        assertEquals(SKIPPED_TIERS, selection.outcome());
        assertTrue(selection.tier().isEmpty());
        assertEquals(List.of(11, 10, 9, 8, 7), bar.probed, "No lower tier may be tapped after a gap");
    }

    @Test
    void oneCardStepsWalkFromT12DownToALowAccountsHighestTier() {
        FakeBar bar = new FakeBar(Set.of(12, 11, 10, 9, 8, 7, 6, 5, 4, 3),
                page(8, 12), page(7, 11), page(6, 10), page(5, 9), page(4, 8), page(3, 7), page(2, 6), page(1, 5));

        TrainingTierSelector.Selection selection = TrainingTierSelector.findHighestUnlocked(bar);

        assertEquals(SELECTED, selection.outcome());
        assertEquals(2, selection.tier().getAsInt());
        assertEquals(6, bar.steps);
        assertEquals(List.of(12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2), bar.probed, "each tier is tapped once");
    }

    @Test
    void reportsUnreadableBarWithoutTappingAnyCard() {
        FakeBar bar = new FakeBar(Set.of(), TrainingTierBarReader.Reading.EMPTY);

        TrainingTierSelector.Selection selection = TrainingTierSelector.findHighestUnlocked(bar);

        assertEquals(UNREADABLE, selection.outcome());
        assertTrue(bar.probed.isEmpty());
    }

    @Test
    void reportsAllLockedAfterReachingT1() {
        FakeBar bar = new FakeBar(Set.of(5, 4, 3, 2, 1), page(1, 5));

        TrainingTierSelector.Selection selection = TrainingTierSelector.findHighestUnlocked(bar);

        assertEquals(ALL_LOCKED, selection.outcome());
        assertEquals(0, bar.steps);
    }

    private static TrainingTierBarReader.Reading page(int lowestTier, int highestTier) {
        List<TrainingTierBarReader.Card> cards = new ArrayList<>();
        for (int tier = highestTier; tier >= lowestTier; tier--) {
            int x = 75 + (tier - lowestTier) * TrainingTierBarReader.CARD_PITCH_PX;
            cards.add(new TrainingTierBarReader.Card(
                    tier,
                    TemplatesEnum.valueOf("TRAINING_INFANTRY_T" + tier),
                    new ImageSearchResultData(true, new PointData(x, 690), 99)));
        }
        return new TrainingTierBarReader.Reading(List.copyOf(cards), 0, 0);
    }

    private static final class FakeBar implements TrainingTierSelector.TierBar {
        private final Set<Integer> locked;
        private final List<TrainingTierBarReader.Reading> pages;
        private final List<Integer> probed = new ArrayList<>();
        private int steps;

        FakeBar(Set<Integer> locked, TrainingTierBarReader.Reading... pages) {
            this.locked = locked;
            this.pages = List.of(pages);
        }

        @Override
        public TrainingTierBarReader.Reading read() {
            return pages.get(Math.min(steps, pages.size() - 1));
        }

        @Override
        public TrainingTierSelector.TierState probe(TrainingTierBarReader.Card card) {
            probed.add(card.tier());
            return locked.contains(card.tier()) ? LOCKED : UNLOCKED;
        }

        @Override
        public void stepTowardLowerTiers() {
            steps++;
        }
    }
}
