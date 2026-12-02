package dev.frostguard.engine.schedule;

import java.time.LocalDateTime;

/**
 * Profiles take turns. A cooldown or a task that is not ready yet is skipped
 * until this profile is started again, instead of leaving the profile idle.
 */
final class ProfileTurnPolicy {
    private ProfileTurnPolicy() { }

    static boolean turnExpired(LocalDateTime started, LocalDateTime now, int limitMinutes) {
        if (started == null || now == null || limitMinutes <= 0) {
            return false;
        }
        return !now.isBefore(started.plusMinutes(limitMinutes));
    }

    static boolean endTurn(boolean anotherProfileEnabled, LocalDateTime sessionStarted,
                           LocalDateTime now, int limitMinutes) {
        return anotherProfileEnabled && turnExpired(sessionStarted, now, limitMinutes);
    }

    static boolean requeueIdleProfile(boolean anotherProfileEnabled, boolean holdingSlot,
                                      LocalDateTime idleSince, LocalDateTime now, int limitMinutes) {
        return anotherProfileEnabled && !holdingSlot && turnExpired(idleSince, now, limitMinutes);
    }

    /**
     * A task that is already due keeps its time and runs on the next turn.
     * A short cooldown is pushed out to the turn limit so this profile does
     * not take the emulator back before the other profiles have run.
     * A longer cooldown stays where it is.
     */
    static LocalDateTime rescheduleSkippedTask(LocalDateTime scheduled, LocalDateTime now, int limitMinutes) {
        LocalDateTime nextTurn = now.plusMinutes(Math.max(1, limitMinutes));
        if (scheduled == null || !scheduled.isAfter(now)) {
            return scheduled == null ? nextTurn : scheduled;
        }
        return scheduled.isBefore(nextTurn) ? nextTurn : scheduled;
    }
}
