package dev.frostguard.tasks.city;

import dev.frostguard.api.domain.PointData;

final class RepeatedResourceReplenishmentFlow {

    enum Outcome {
        READY,
        /** Obtain more opened but the footer control could not be classified. */
        REPLENISH_BUTTON_MISSING,
        /**
         * Obtain more is open and Replenish All is grey. Owned items cannot
         * cover the shortfall; gem Buy & Use must not be tapped.
         */
        REPLENISH_DISABLED,
        /**
         * Obtain more is open for a non-bag currency (e.g. Refined Fire Crystal)
         * that has no Replenish All control, only pack/lab/merchant links.
         */
        REPLENISH_UNAVAILABLE,
        LIMIT_REACHED
    }

    record Result(Outcome outcome, int replenishedResources) {

        boolean ready() {
            return outcome == Outcome.READY;
        }

        boolean resourceShortfall() {
            return outcome == Outcome.REPLENISH_DISABLED || outcome == Outcome.REPLENISH_UNAVAILABLE;
        }
    }

    interface Ui {

        PointData findReplenishAll();

        PointData findObtain();

        void openObtain(PointData point);

        void replenishAndConfirm(PointData point);

        /** Classifies the footer when the blue Replenish All template misses. */
        ReplenishAllButton.State classifyReplenishAll();

        /** Returns true when the "Obtain more" popup is confirmed visible on screen. */
        default boolean isObtainMoreOpen() {
            return false;
        }
    }

    private RepeatedResourceReplenishmentFlow() {
    }

    static Result run(Ui ui, int maxReplenishments) {
        int replenishedResources = 0;

        while (replenishedResources < maxReplenishments) {
            PointData replenishAll = ui.findReplenishAll();
            if (replenishAll == null) {
                PointData obtain = ui.findObtain();
                if (obtain == null) {
                    return new Result(Outcome.READY, replenishedResources);
                }

                ui.openObtain(obtain);
                replenishAll = ui.findReplenishAll();
                if (replenishAll == null) {
                    ReplenishAllButton.State state = ui.classifyReplenishAll();
                    if (state == ReplenishAllButton.State.DISABLED) {
                        return new Result(Outcome.REPLENISH_DISABLED, replenishedResources);
                    }
                    if (ui.isObtainMoreOpen()) {
                        return new Result(Outcome.REPLENISH_UNAVAILABLE, replenishedResources);
                    }
                    return new Result(Outcome.REPLENISH_BUTTON_MISSING, replenishedResources);
                }
            }

            ui.replenishAndConfirm(replenishAll);
            replenishedResources++;
        }

        if (ui.findReplenishAll() != null || ui.findObtain() != null) {
            return new Result(Outcome.LIMIT_REACHED, replenishedResources);
        }
        return new Result(Outcome.READY, replenishedResources);
    }
}
