package dev.frostguard.tasks.combat;

/**
 * Rallies one visit may still start. The game counts Special Rewards down from a fixed daily number,
 * so rallies already done today, by the bot or by hand, are known from its counter alone.
 */
final class PolarSpecialRewardsBudget {

    static final int REWARDS_PER_DAY = 10;

    private final int dailyLimit;
    private Integer remaining;

    PolarSpecialRewardsBudget(int dailyLimit) {
        this.dailyLimit = Math.max(1, Math.min(REWARDS_PER_DAY, dailyLimit));
    }

    int dailyLimit() {
        return dailyLimit;
    }

    boolean requiresInitialRead() {
        return remaining == null;
    }

    void recordInitialRead(int count) {
        if (remaining != null) {
            throw new IllegalStateException("Special rewards were already read for this visit");
        }
        if (count < 0) {
            throw new IllegalArgumentException("Special rewards count cannot be negative");
        }
        int rewardsToLeave = REWARDS_PER_DAY - dailyLimit;
        remaining = Math.max(0, Math.min(dailyLimit, count - rewardsToLeave));
    }

    boolean isExhausted() {
        return remaining != null && remaining == 0;
    }

    int consumeConfirmedRally() {
        if (remaining == null) {
            throw new IllegalStateException("Cannot consume special rewards before reading the visit budget");
        }
        if (remaining == 0) {
            throw new IllegalStateException("Cannot consume an exhausted special rewards budget");
        }
        remaining--;
        return remaining;
    }

    int remaining() {
        if (remaining == null) {
            throw new IllegalStateException("Special rewards have not been read for this visit");
        }
        return remaining;
    }
}
