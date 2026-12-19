package dev.frostguard.tasks.city;

import java.util.OptionalInt;

/**
 * Finds the highest unlocked troop tier, starting with the bar at its higher-tier end.
 *
 * <p>Every card on the current page is probed from the highest tier down before the bar moves. The bar
 * then moves by a short overlapping step, and a lower tier is selected only when the new page joins the
 * tiers already confirmed locked. The previous selector swiped to the lower-tier end after any miss, so one
 * unmatched locked card at the top made T5 the first visible match on every account below T11.</p>
 */
final class TrainingTierSelector {

    enum TierState {
        LOCKED,
        UNLOCKED
    }

    enum Outcome {
        SELECTED,
        /** No card on the page matched with enough confidence to fix the tier order. */
        UNREADABLE,
        /** A page step skipped tiers between the last confirmed-locked card and the new page. */
        SKIPPED_TIERS,
        /** Every tier down to T1 was confirmed locked. */
        ALL_LOCKED,
        PAGE_LIMIT
    }

    interface TierBar {
        TrainingTierBarReader.Reading read();

        TierState probe(TrainingTierBarReader.Card card);

        void stepTowardLowerTiers();
    }

    /**
     * @param firstPage reading at the higher-tier end, kept for the T12 and template-miss diagnostics
     * @param failedPage reading that ended the search without a selection, or {@code null}
     */
    record Selection(Outcome outcome, OptionalInt tier,
                     TrainingTierBarReader.Reading firstPage,
                     TrainingTierBarReader.Reading failedPage) {
    }

    /*
     * From the higher-tier end (T8-T12 visible) seven one-card steps reach T1-T5. Touch slop can shorten a
     * drag, so a few extra pages are allowed before PAGE_LIMIT.
     */
    static final int MAX_PAGES = 10;

    private TrainingTierSelector() {}

    static Selection findHighestUnlocked(TierBar bar) {
        TrainingTierBarReader.Reading firstPage = null;
        Integer lowestProbed = null;
        for (int page = 0; page < MAX_PAGES; page++) {
            TrainingTierBarReader.Reading reading = bar.read();
            if (firstPage == null) {
                firstPage = reading;
            }
            if (reading.isEmpty()) {
                return new Selection(Outcome.UNREADABLE, OptionalInt.empty(), firstPage, reading);
            }
            if (lowestProbed != null && reading.highestTier() < lowestProbed - 1) {
                return new Selection(Outcome.SKIPPED_TIERS, OptionalInt.empty(), firstPage, reading);
            }

            for (TrainingTierBarReader.Card card : reading.cardsDescending()) {
                if (lowestProbed != null && card.tier() >= lowestProbed) {
                    continue;
                }
                lowestProbed = card.tier();
                if (bar.probe(card) == TierState.UNLOCKED) {
                    return new Selection(Outcome.SELECTED, OptionalInt.of(card.tier()), firstPage, null);
                }
            }

            if (lowestProbed != null && lowestProbed <= 1) {
                return new Selection(Outcome.ALL_LOCKED, OptionalInt.empty(), firstPage, null);
            }
            bar.stepTowardLowerTiers();
        }
        return new Selection(Outcome.PAGE_LIMIT, OptionalInt.empty(), firstPage, null);
    }
}
