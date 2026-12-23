package dev.frostguard.tasks.combat;

import dev.frostguard.api.domain.MarchActivityType;
import dev.frostguard.api.domain.MarchSlotAvailability;
import dev.frostguard.api.domain.MarchSlotState;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Predicted return times of the polar rallies one profile launched.
 *
 * <p>A prediction assumes the full gathering time, but a rally departs as soon as it fills, so its
 * march can be home minutes earlier. The March Queue is therefore the authority on how many rallies
 * can still be out; predictions only identify how many of the occupied marches are ours.
 */
final class PolarRallyTracker {

    /** Short enough to catch a rally that filled early, long enough not to loop on the queue panel. */
    static final Duration EARLY_RETURN_RECHECK = Duration.ofSeconds(45);

    private static final Set<MarchActivityType> NEVER_A_RALLY = Set.of(
            MarchActivityType.GATHER,
            MarchActivityType.REINFORCEMENT,
            MarchActivityType.ENCAMPMENT,
            MarchActivityType.GARRISONED);

    private final List<LocalDateTime> predictedReturns = new ArrayList<>();

    synchronized void recordLaunch(LocalDateTime predictedReturn) {
        predictedReturns.add(predictedReturn);
        predictedReturns.sort(Comparator.naturalOrder());
    }

    synchronized int activeCount(LocalDateTime now) {
        predictedReturns.removeIf(now::isAfter);
        return predictedReturns.size();
    }

    /** Earliest predicted return, or null when no rally is tracked. */
    synchronized LocalDateTime earliestReturn(LocalDateTime now) {
        return activeCount(now) == 0 ? null : predictedReturns.get(0);
    }

    /**
     * Drops the rallies the queue proves are home and returns how many may still be out. An empty
     * queue means it could not be read, which proves nothing.
     */
    synchronized int reconcile(List<MarchSlotState> marchQueue, LocalDateTime now) {
        int tracked = activeCount(now);
        if (marchQueue == null || marchQueue.isEmpty()) {
            return tracked;
        }
        int possiblyOut = (int) marchQueue.stream().filter(PolarRallyTracker::mayHoldRally).count();
        while (predictedReturns.size() > possiblyOut) {
            predictedReturns.remove(0);
        }
        return predictedReturns.size();
    }

    /**
     * Pulls the next wake-up forward while rallies are out. Profiles that share the bot keep the
     * planned time, because every extra wake-up there costs an account switch.
     */
    synchronized LocalDateTime nextCheckAt(LocalDateTime planned, boolean onlyEnabledProfile, LocalDateTime now) {
        if (!onlyEnabledProfile || activeCount(now) == 0) {
            return planned;
        }
        LocalDateTime recheck = now.plus(EARLY_RETURN_RECHECK);
        return planned.isAfter(recheck) ? recheck : planned;
    }

    private static boolean mayHoldRally(MarchSlotState slot) {
        return slot.availability() != MarchSlotAvailability.IDLE
                && slot.availability() != MarchSlotAvailability.LOCKED
                && !NEVER_A_RALLY.contains(slot.activityType());
    }
}
