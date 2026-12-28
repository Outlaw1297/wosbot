package dev.frostguard.tasks.dailies;

/**
 * Collects completed Intel missions with Claim All. The button can stay green
 * when a tap is ignored or another mission finishes during the claim.
 */
final class IntelClaimAll {

    static final int MAX_TAPS = 2;

    interface Host {
        int completedMarkers();

        void tapClaimAll();

        boolean claimAllActive();

        int claimIndividually();

        void info(String message);

        void warn(String message);
    }

    private IntelClaimAll() {
    }

    static int collect(Host host) {
        int claimed = 0;
        int completed = Math.max(1, host.completedMarkers());
        for (int tap = 1; tap <= MAX_TAPS; tap++) {
            host.info("Intel Claim All detected. Collecting " + completed + " completed mission(s) with one action.");
            host.tapClaimAll();
            if (!host.claimAllActive()) {
                host.info("Intel Claim All is no longer active.");
                return claimed + completed;
            }
            int remaining = Math.max(1, host.completedMarkers());
            claimed += Math.max(0, completed - remaining);
            completed = remaining;
            if (tap < MAX_TAPS) {
                host.info("Intel Claim All is still green; tapping it again.");
            }
        }
        host.info("Intel Claim All stayed green. Collecting completed markers individually.");
        claimed += host.claimIndividually();
        if (host.claimAllActive()) {
            host.warn("Intel Claim All is still green after collecting completed markers individually.");
        }
        return claimed;
    }
}
