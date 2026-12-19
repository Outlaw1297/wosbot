package dev.frostguard.tasks.city;

import dev.frostguard.api.configs.TemplatesEnum;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Walks the troop-tier bar from its higher-tier end toward lower tiers.
 *
 * <p>Cards are ordered by tier, so a tier that is missing before any card has
 * been seen is above the highest card on the bar and needs no movement. Once a
 * card has been seen, a missing tier sits off the left edge: the bar takes a
 * short step toward lower tiers and the same tier is probed again, a bounded
 * number of times. Moving after every miss, or by more than one card, pushes
 * the next higher tiers off the right edge before they are probed.
 */
final class TrainingTierSelector {

    enum TierState {
        NOT_VISIBLE,
        LOCKED,
        UNLOCKED
    }

    private TrainingTierSelector() {}

    static Optional<TemplatesEnum> findHighestUnlocked(
            List<TemplatesEnum> descendingTiers,
            Function<TemplatesEnum, TierState> probe,
            Runnable stepTowardLowerTiers,
            int maxStepsPerTier,
            int maxSteps) {
        boolean cardSeen = false;
        int steps = 0;
        int stepsForTier = 0;
        int index = 0;
        while (index < descendingTiers.size()) {
            TemplatesEnum tier = descendingTiers.get(index);
            TierState state = probe.apply(tier);
            if (state == TierState.UNLOCKED) {
                return Optional.of(tier);
            }
            if (state == TierState.NOT_VISIBLE && cardSeen
                    && stepsForTier < maxStepsPerTier && steps < maxSteps) {
                stepTowardLowerTiers.run();
                steps++;
                stepsForTier++;
                continue;
            }
            if (state == TierState.LOCKED) {
                cardSeen = true;
            }
            index++;
            stepsForTier = 0;
        }
        return Optional.empty();
    }
}
