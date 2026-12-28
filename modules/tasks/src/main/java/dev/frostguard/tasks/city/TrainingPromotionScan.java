package dev.frostguard.tasks.city;

/** Brings the next troop tier into view while scanning upward for promotable troops. */
final class TrainingPromotionScan {

    interface TierBar {
        TrainingTierBarReader.Reading read();

        void stepTowardHigherTiers();

        void resetToLowerEnd();
    }

    static final int MAX_STEPS = 3;

    private TrainingPromotionScan() {
    }

    /** Returns the card for {@code tier}, or {@code null} when it cannot be brought into view. */
    static TrainingTierBarReader.Card reveal(TierBar bar, int tier) {
        TrainingTierBarReader.Reading reading = bar.read();
        if (!reading.isEmpty() && reading.lowestTier() > tier) {
            bar.resetToLowerEnd();
            reading = bar.read();
        }
        for (int step = 0; ; step++) {
            TrainingTierBarReader.Card card = find(reading, tier);
            if (card != null || step == MAX_STEPS) {
                return card;
            }
            if (reading.isEmpty() || reading.highestTier() > tier) {
                return null;
            }
            bar.stepTowardHigherTiers();
            reading = bar.read();
        }
    }

    private static TrainingTierBarReader.Card find(TrainingTierBarReader.Reading reading, int tier) {
        for (TrainingTierBarReader.Card card : reading.cardsDescending()) {
            if (card.tier() == tier) {
                return card;
            }
        }
        return null;
    }
}
