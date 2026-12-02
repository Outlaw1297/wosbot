package dev.frostguard.engine.schedule;

import java.util.Set;

/**
 * One emulator round. Priority still chooses who starts when several profiles
 * have due work. A profile that has already finished its pass stays off the
 * emulator until every other profile with due work has finished too.
 */
final class ProfileRotation {

    private final java.util.Set<Long> finishedThisRound = new java.util.HashSet<>();

    synchronized boolean mayTakeSlot(long profileId, Set<Long> otherProfilesWithDueWork) {
        boolean anotherStillDue = false;
        if (otherProfilesWithDueWork != null) {
            for (Long otherId : otherProfilesWithDueWork) {
                if (otherId != null && otherId != profileId && !finishedThisRound.contains(otherId)) {
                    anotherStillDue = true;
                    break;
                }
            }
        }
        if (finishedThisRound.contains(profileId) && anotherStillDue) {
            return false;
        }
        if (finishedThisRound.contains(profileId)) {
            finishedThisRound.clear();
        }
        return true;
    }

    synchronized void finishedPass(long profileId) {
        finishedThisRound.add(profileId);
    }

    synchronized void reset() {
        finishedThisRound.clear();
    }
}
