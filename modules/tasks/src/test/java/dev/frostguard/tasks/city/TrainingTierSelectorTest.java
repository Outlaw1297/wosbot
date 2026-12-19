package dev.frostguard.tasks.city;

import dev.frostguard.api.configs.TemplatesEnum;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T1;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T10;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T11;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T2;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T3;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T4;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T5;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T6;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T7;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T8;
import static dev.frostguard.api.configs.TemplatesEnum.TRAINING_INFANTRY_T9;
import static dev.frostguard.tasks.city.TrainingTierSelector.TierState.LOCKED;
import static dev.frostguard.tasks.city.TrainingTierSelector.TierState.NOT_VISIBLE;
import static dev.frostguard.tasks.city.TrainingTierSelector.TierState.UNLOCKED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrainingTierSelectorTest {

    private static final List<TemplatesEnum> DESCENDING_TIERS = List.of(
            TRAINING_INFANTRY_T10,
            TRAINING_INFANTRY_T9,
            TRAINING_INFANTRY_T8);

    private static final List<TemplatesEnum> ALL_INFANTRY_TIERS = List.of(
            TRAINING_INFANTRY_T11, TRAINING_INFANTRY_T10, TRAINING_INFANTRY_T9,
            TRAINING_INFANTRY_T8, TRAINING_INFANTRY_T7, TRAINING_INFANTRY_T6,
            TRAINING_INFANTRY_T5, TRAINING_INFANTRY_T4, TRAINING_INFANTRY_T3,
            TRAINING_INFANTRY_T2, TRAINING_INFANTRY_T1);

    @Test
    void skipsVisibleLockedTiersAndSelectsHighestUnlockedTier() {
        Map<TemplatesEnum, TrainingTierSelector.TierState> states = new EnumMap<>(TemplatesEnum.class);
        states.put(TRAINING_INFANTRY_T10, LOCKED);
        states.put(TRAINING_INFANTRY_T9, LOCKED);
        states.put(TRAINING_INFANTRY_T8, UNLOCKED);

        Optional<TemplatesEnum> selected = select(DESCENDING_TIERS,
                tier -> states.getOrDefault(tier, NOT_VISIBLE), () -> { });

        assertEquals(Optional.of(TRAINING_INFANTRY_T8), selected);
    }

    @Test
    void stopsProbingAfterFirstUnlockedTier() {
        List<TemplatesEnum> probed = new ArrayList<>();

        Optional<TemplatesEnum> selected = select(DESCENDING_TIERS,
                tier -> {
                    probed.add(tier);
                    return tier == TRAINING_INFANTRY_T9 ? UNLOCKED : LOCKED;
                },
                () -> { });

        assertEquals(Optional.of(TRAINING_INFANTRY_T9), selected);
        assertEquals(List.of(TRAINING_INFANTRY_T10, TRAINING_INFANTRY_T9), probed);
    }

    @Test
    void returnsEmptyWhenNoTierIsConfirmedUnlocked() {
        Optional<TemplatesEnum> selected = select(DESCENDING_TIERS,
                tier -> tier == TRAINING_INFANTRY_T10 ? LOCKED : NOT_VISIBLE, () -> { });

        assertTrue(selected.isEmpty());
    }

    @Test
    void doesNotMoveTheBarForTiersAboveTheHighestCard() {
        int[] steps = {0};

        Optional<TemplatesEnum> selected = select(ALL_INFANTRY_TIERS,
                tier -> tier == TRAINING_INFANTRY_T11 ? NOT_VISIBLE
                        : tier == TRAINING_INFANTRY_T10 ? UNLOCKED : LOCKED,
                () -> steps[0]++);

        assertEquals(Optional.of(TRAINING_INFANTRY_T10), selected);
        assertEquals(0, steps[0], "A missing tier above every visible card must not slide the bar");
    }

    @Test
    void doesNotMoveTheBarWhenNoCardIsRecognised() {
        int[] steps = {0};

        Optional<TemplatesEnum> selected = select(ALL_INFANTRY_TIERS, tier -> NOT_VISIBLE, () -> steps[0]++);

        assertTrue(selected.isEmpty());
        assertEquals(0, steps[0]);
    }

    @Test
    void reProbesATierOffTheLeftEdgeAfterEachStep() {
        List<TemplatesEnum> probed = new ArrayList<>();
        int[] steps = {0};

        Optional<TemplatesEnum> selected = select(DESCENDING_TIERS,
                tier -> {
                    probed.add(tier);
                    if (tier == TRAINING_INFANTRY_T10) {
                        return LOCKED;
                    }
                    return steps[0] >= 1 ? UNLOCKED : NOT_VISIBLE;
                },
                () -> steps[0]++);

        assertEquals(Optional.of(TRAINING_INFANTRY_T9), selected);
        assertEquals(1, steps[0]);
        assertEquals(List.of(TRAINING_INFANTRY_T10, TRAINING_INFANTRY_T9, TRAINING_INFANTRY_T9), probed);
    }

    @Test
    void boundsStepsForATierThatNeverAppears() {
        int[] steps = {0};

        Optional<TemplatesEnum> selected = select(DESCENDING_TIERS,
                tier -> tier == TRAINING_INFANTRY_T10 ? LOCKED : NOT_VISIBLE,
                () -> steps[0]++);

        assertTrue(selected.isEmpty());
        assertEquals(2 * TrainingTroopTierBar.PROBE_STEPS_PER_TIER, steps[0]);
    }

    /**
     * Drives the selector against a simulated card bar that starts at its
     * higher-tier end and moves by the real probe step. Every account shape,
     * from a five-card bar to all eleven tiers, must land on its highest
     * unlocked tier for any plausible card pitch.
     */
    @Test
    void probeStepReachesTheHighestUnlockedTierOnEveryBarShape() {
        int stepPx = TrainingTroopTierBar.probeStepTowardLowerTo().getX()
                - TrainingTroopTierBar.probeStepTowardLowerFrom().getX();
        for (int pitch : new int[] {110, 135, 170}) {
            for (int highestCard = 5; highestCard <= 11; highestCard++) {
                for (int unlocked = 1; unlocked <= highestCard; unlocked++) {
                    SimulatedTierBar bar = new SimulatedTierBar(pitch, highestCard, unlocked, stepPx);

                    Optional<TemplatesEnum> selected = select(ALL_INFANTRY_TIERS, bar::probe, bar::step);

                    assertEquals(Optional.of(ALL_INFANTRY_TIERS.get(11 - unlocked)), selected,
                            "pitch=" + pitch + " highestCard=T" + highestCard + " unlocked=T" + unlocked);
                }
            }
        }
    }

    private static Optional<TemplatesEnum> select(List<TemplatesEnum> tiers,
            Function<TemplatesEnum, TrainingTierSelector.TierState> probe,
            Runnable step) {
        return TrainingTierSelector.findHighestUnlocked(tiers, probe, step,
                TrainingTroopTierBar.PROBE_STEPS_PER_TIER, TrainingTroopTierBar.PROBE_MAX_STEPS);
    }

    /** Cards T1..Tn left to right; a card matches only when fully inside the 720 px viewport. */
    private static final class SimulatedTierBar {
        private static final int VIEWPORT = 720;
        private static final int CARD_WIDTH = 74;
        private static final int EDGE_PADDING = 20;

        private final int pitch;
        private final int highestCard;
        private final int unlocked;
        private final int stepPx;
        private int scroll;

        SimulatedTierBar(int pitch, int highestCard, int unlocked, int stepPx) {
            this.pitch = pitch;
            this.highestCard = highestCard;
            this.unlocked = unlocked;
            this.stepPx = stepPx;
            this.scroll = maxScroll();
        }

        TrainingTierSelector.TierState probe(TemplatesEnum template) {
            int tier = Integer.parseInt(template.name().substring(template.name().lastIndexOf('T') + 1));
            if (tier > highestCard) {
                return NOT_VISIBLE;
            }
            int left = EDGE_PADDING + (tier - 1) * pitch - scroll;
            if (left < 0 || left + CARD_WIDTH > VIEWPORT) {
                return NOT_VISIBLE;
            }
            return tier <= unlocked ? UNLOCKED : LOCKED;
        }

        void step() {
            scroll = Math.max(0, scroll - stepPx);
        }

        private int maxScroll() {
            int content = 2 * EDGE_PADDING + (highestCard - 1) * pitch + CARD_WIDTH;
            return Math.max(0, content - VIEWPORT);
        }
    }
}
