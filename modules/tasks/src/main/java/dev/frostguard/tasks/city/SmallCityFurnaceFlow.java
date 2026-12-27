package dev.frostguard.tasks.city;

import java.time.Duration;
import java.time.LocalDateTime;

import dev.frostguard.api.domain.PointData;

/**
 * Raises the furnace of a city without a left sidebar, or first the building it requires.
 * Only a return to the city proves a started upgrade.
 */
final class SmallCityFurnaceFlow {

    /** Production and gathering need hours to cover a shortfall at this size. */
    static final Duration SHORTFALL_WAIT = Duration.ofHours(2);
    static final Duration RETRY = Duration.ofMinutes(30);
    static final Duration UNREAD_TIMER = Duration.ofMinutes(60);
    private static final int MAX_STEPS = 8;
    private static final int MAX_BUILDINGS = 3;

    enum Outcome {
        STARTED,
        /** The required building is being upgraded or trains troops. */
        BUILDING_BUSY,
        RESOURCE_SHORTFALL,
        FURNACE_NOT_REACHED,
        /** A page or requirement this flow does not know. */
        NOT_RECOGNIZED,
        /** Upgrade was tapped, but the city did not come back. */
        NOT_CONFIRMED;

        boolean isUnknown() {
            return this == FURNACE_NOT_REACHED || this == NOT_RECOGNIZED || this == NOT_CONFIRMED;
        }
    }

    /** @param duration the started upgrade's duration, or null when it was not read */
    record Result(Outcome outcome, Duration duration) {

        LocalDateTime nextVisit(LocalDateTime now) {
            return now.plus(switch (outcome) {
                case STARTED -> duration == null ? UNREAD_TIMER : duration;
                case RESOURCE_SHORTFALL -> SHORTFALL_WAIT;
                default -> RETRY;
            });
        }
    }

    enum Building {
        PAGE_OPENED,
        BUSY,
        NOT_RECOGNIZED
    }

    interface Ui {
        boolean openFurnaceRequirements();

        /** The requirements page once it is on screen, or null. */
        SmallCityUpgradePage readPage();

        Building openRequiredBuilding(PointData go);

        RepeatedResourceReplenishmentFlow.Result replenish();

        Duration readDuration(SmallCityUpgradePage page);

        /** Taps Upgrade and reports whether the city came back. */
        boolean start(SmallCityUpgradePage page);
    }

    private SmallCityFurnaceFlow() {
    }

    static Result run(Ui ui) {
        if (!ui.openFurnaceRequirements()) {
            return new Result(Outcome.FURNACE_NOT_REACHED, null);
        }
        int buildings = 0;
        for (int step = 0; step < MAX_STEPS; step++) {
            SmallCityUpgradePage page = ui.readPage();
            if (page == null) {
                return new Result(Outcome.NOT_RECOGNIZED, null);
            }
            // The building comes first: it needs resources too, and the furnace cannot start without it.
            if (page.go() != null) {
                if (++buildings > MAX_BUILDINGS) {
                    return new Result(Outcome.NOT_RECOGNIZED, null);
                }
                Building opened = ui.openRequiredBuilding(page.go());
                if (opened != Building.PAGE_OPENED) {
                    return new Result(opened == Building.BUSY ? Outcome.BUILDING_BUSY : Outcome.NOT_RECOGNIZED, null);
                }
                continue;
            }
            if (page.obtain() != null) {
                RepeatedResourceReplenishmentFlow.Result refill = ui.replenish();
                if (refill.resourceShortfall()) {
                    return new Result(Outcome.RESOURCE_SHORTFALL, null);
                }
                if (!refill.ready()) {
                    return new Result(Outcome.NOT_RECOGNIZED, null);
                }
                continue;
            }
            if (!page.enabled()) {
                return new Result(Outcome.NOT_RECOGNIZED, null);
            }
            Duration duration = ui.readDuration(page);
            return ui.start(page) ? new Result(Outcome.STARTED, duration) : new Result(Outcome.NOT_CONFIRMED, null);
        }
        return new Result(Outcome.NOT_RECOGNIZED, null);
    }
}
