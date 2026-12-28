package dev.frostguard.tasks.economy;

/** Selects the Storehouse beside a centered Research Center. */
final class StorehouseOpenFlow {

    static final int ATTEMPTS = 2;

    interface Actions {
        boolean centerOnResearchCenter();

        void tapStorehouse();

        boolean isStorehouseSelected();

        void onMiss(int attempt);
    }

    enum Result {
        OPENED, RESEARCH_CENTER_MISSING, STOREHOUSE_MISSING
    }

    private StorehouseOpenFlow() {
    }

    static Result open(Actions actions) {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            if (!actions.centerOnResearchCenter()) {
                return Result.RESEARCH_CENTER_MISSING;
            }
            actions.tapStorehouse();
            if (actions.isStorehouseSelected()) {
                return Result.OPENED;
            }
            actions.onMiss(attempt);
        }
        return Result.STOREHOUSE_MISSING;
    }
}
