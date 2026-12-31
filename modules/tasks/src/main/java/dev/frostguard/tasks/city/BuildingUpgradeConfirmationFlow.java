package dev.frostguard.tasks.city;

final class BuildingUpgradeConfirmationFlow {

    enum Outcome {
        CONFIRMED,
        BUTTON_NOT_FOUND,
        POSTCONDITION_NOT_MET
    }

    interface Ui {
        boolean tapDetectedUpgrade();

        void waitForTransition();

        boolean isConfirmationPending();

        /** Closes a sale offer shown after the upgrade and returns whether one was closed. */
        default boolean dismissSaleOffer() {
            return false;
        }
    }

    private BuildingUpgradeConfirmationFlow() {
    }

    static Outcome run(Ui ui, int postconditionAttempts) {
        if (!ui.tapDetectedUpgrade()) {
            return Outcome.BUTTON_NOT_FOUND;
        }

        if (settled(ui, postconditionAttempts)) {
            return Outcome.CONFIRMED;
        }
        if (ui.dismissSaleOffer() && settled(ui, postconditionAttempts)) {
            return Outcome.CONFIRMED;
        }
        return Outcome.POSTCONDITION_NOT_MET;
    }

    private static boolean settled(Ui ui, int attempts) {
        for (int attempt = 0; attempt < attempts; attempt++) {
            ui.waitForTransition();
            if (!ui.isConfirmationPending()) {
                return true;
            }
        }
        return false;
    }
}
