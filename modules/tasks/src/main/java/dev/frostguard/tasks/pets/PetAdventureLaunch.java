package dev.frostguard.tasks.pets;

import java.util.List;
import java.util.Set;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;

/**
 * Starts one idle Pet Adventure chest. Scheduling and leaving the overlay
 * stay with the caller.
 */
final class PetAdventureLaunch {

    static final int STAMINA_PER_CHEST = 10;

    /** Red hint line that replaces Start on the Select Pet overlay. */
    static final AreaData SELECT_PET_HINT = AreaData.of(80, 980, 640, 1040);

    /**
     * The pet picker can finish opening well after the Select Pet tap: saved
     * misses show a complete Start button on the diagnostic frame.
     */
    static final int AFTER_SELECT_CHECKS = 6;
    static final long AFTER_SELECT_POLL_MS = 400;
    private static final int SELECT_TAPS = 2;

    private static final List<TemplatesEnum> CHEST_PRIORITY = List.of(
            TemplatesEnum.PETS_CHEST_RED,
            TemplatesEnum.PETS_CHEST_PURPLE,
            TemplatesEnum.PETS_CHEST_BLUE);

    private static final SearchConfig CHEST_CANDIDATES = SearchConfig.builder()
            .withMaxAttempts(3)
            .withThreshold(90)
            .withDelay(200L)
            .withMaxResults(3)
            .build();

    private static final SearchConfig ADVENTURE_TIMERS = SearchConfig.builder()
            .withMaxAttempts(1)
            .withThreshold((int) PetAdventureDecisions.TIMER_THRESHOLD)
            .withMaxResults(5)
            .build();

    enum Outcome {
        STARTED,
        NOT_FOUND,
        NO_ATTEMPTS,
        INSUFFICIENT_POWER,
        NO_FREE_PET,
        UNKNOWN
    }

    record Result(Outcome outcome, String reason, String snapshotType, boolean unverified, boolean onMap) {
        static Result of(Outcome outcome) {
            return new Result(outcome, "", "", false, false);
        }

        static Result unknown(String reason, String snapshotType) {
            return new Result(Outcome.UNKNOWN, reason, snapshotType, false, false);
        }

        static Result unverified(String reason) {
            return new Result(Outcome.UNKNOWN, reason, "start-outcome", true, false);
        }

        static Result blockedOnMap() {
            return new Result(Outcome.INSUFFICIENT_POWER, "", "", false, true);
        }
    }

    interface Host {
        List<ImageSearchResultData> locateAll(TemplatesEnum template, SearchConfig config);

        ImageSearchResultData locate(TemplatesEnum template);

        void tap(ImageSearchResultData hit);

        void tapControl(PointData point);

        void sleep(long millis);

        void subtractStamina(int amount);

        void info(String message);

        /** OCR of the Select Pet hint strip; empty when unavailable. */
        String readPetPowerHint();

        default void back() {
        }

        /** Whether the current frame shows the running treasure-spot overlay. */
        default boolean runningOverlayVisible() {
            return false;
        }
    }

    private PetAdventureLaunch() {
    }

    /**
     * @param blocked chest tiers already refused for low pet power on this visit;
     *                newly refused tiers are added so later scans skip them
     */
    static Result startFirstIdle(Host host, Set<TemplatesEnum> blocked) {
        for (TemplatesEnum chest : CHEST_PRIORITY) {
            if (blocked.contains(chest)) {
                continue;
            }
            Result result = startIdleChest(host, chest);
            if (result.outcome() == Outcome.NOT_FOUND) {
                continue;
            }
            if (result.outcome() != Outcome.INSUFFICIENT_POWER) {
                return result;
            }
            blocked.add(chest);
            if (chest == CHEST_PRIORITY.getLast()) {
                return result;
            }
            if (!closeSelectPet(host, chest)) {
                return Result.unknown("could not return to the map after the power gate", "power-gate-return");
            }
            host.info("Trying a lower Pet Adventure chest after " + chest + " needed more pet power");
        }
        return blocked.isEmpty() ? Result.of(Outcome.NOT_FOUND) : Result.blockedOnMap();
    }

    /** Select Pet sits on top of the treasure-spot overlay, so the map is two Backs away. */
    private static boolean closeSelectPet(Host host, TemplatesEnum chest) {
        host.back();
        host.sleep(500);
        ImageSearchResultData select = host.locate(TemplatesEnum.PETS_CHEST_SELECT);
        if (select == null || !select.isFound()) {
            return false;
        }
        host.back();
        host.sleep(500);
        ImageSearchResultData pin = host.locate(chest);
        return pin != null && pin.isFound();
    }

    static Result startIdleChest(Host host, TemplatesEnum chestTemplate) {
        List<ImageSearchResultData> chests = host.locateAll(chestTemplate, CHEST_CANDIDATES);
        List<ImageSearchResultData> timers = host.locateAll(
                TemplatesEnum.PETS_CHEST_ADVENTURE_TIMER, ADVENTURE_TIMERS);
        if (chests == null || chests.isEmpty()) {
            return Result.of(Outcome.NOT_FOUND);
        }

        ImageSearchResultData idle = null;
        for (ImageSearchResultData chestResult : chests) {
            if (chestResult == null || !chestResult.isFound()) {
                continue;
            }
            if (PetAdventureDecisions.occupiedByTimer(chestResult.getPoint(), timers)) {
                host.info("Skipping " + chestTemplate + " already in adventure at "
                        + chestResult.getPoint());
                continue;
            }
            idle = chestResult;
            break;
        }
        if (idle == null) {
            return Result.of(Outcome.NOT_FOUND);
        }

        host.info("Found " + chestTemplate + ". Attempting to start adventure");
        host.tapControl(idle.getPoint());
        host.sleep(500);

        ImageSearchResultData selectButton = host.locate(TemplatesEnum.PETS_CHEST_SELECT);
        if (selectButton == null || !selectButton.isFound()) {
            return Result.unknown(
                    "Select control was missing for " + chestTemplate, "select-control");
        }

        AfterSelect afterSelect = openPetPicker(host, selectButton);
        if (afterSelect.startButton() != null) {
            host.tap(afterSelect.startButton());
            host.sleep(1000);
            ImageSearchResultData startStillVisible = host.locate(TemplatesEnum.PETS_CHEST_START);
            if (startStillVisible != null && startStillVisible.isFound()) {
                return Result.unknown(
                        "Start control remained visible after the tap", "start-unconfirmed");
            }
            ImageSearchResultData inAdventure = host.locate(TemplatesEnum.PETS_CHEST_IN_ADVENTURE);
            if (PetAdventureDecisions.inAdventureOverlay(inAdventure)
                    || host.runningOverlayVisible()) {
                host.subtractStamina(STAMINA_PER_CHEST);
                host.info("Started " + chestTemplate + " adventure (consumed "
                        + STAMINA_PER_CHEST + " stamina)");
                return Result.of(Outcome.STARTED);
            }
            return Result.unverified(
                    "Start tap was sent but the adventure state was not confirmed");
        }

        if (afterSelect.noAttempts()) {
            return Result.of(Outcome.NO_ATTEMPTS);
        }
        String hint = host.readPetPowerHint();
        if (PetAdventureDecisions.insufficientPetPower(hint)) {
            host.info("Pet Adventure blocked: insufficient pet power for " + chestTemplate);
            return Result.of(Outcome.INSUFFICIENT_POWER);
        }
        if (PetAdventureDecisions.petAdventuringElsewhere(hint)) {
            host.info("No free pet for " + chestTemplate + ": " + hint.trim());
            return Result.of(Outcome.NO_FREE_PET);
        }
        return Result.unknown(
                "neither Start nor No Attempts was detected for " + chestTemplate, "start-status");
    }

    private record AfterSelect(ImageSearchResultData startButton, boolean noAttempts) {
        private boolean answered() {
            return startButton != null || noAttempts;
        }
    }

    /**
     * Taps Select Pet and waits for the picker or the no-attempts message. The
     * tap is repeated once, and only while the treasure sheet is still open.
     */
    private static AfterSelect openPetPicker(Host host, ImageSearchResultData selectButton) {
        ImageSearchResultData select = selectButton;
        AfterSelect result = new AfterSelect(null, false);
        for (int tap = 1; tap <= SELECT_TAPS; tap++) {
            host.tap(select);
            result = awaitAfterSelect(host);
            if (result.answered()) {
                return result;
            }
            select = host.locate(TemplatesEnum.PETS_CHEST_SELECT);
            if (select == null || !select.isFound()) {
                return result;
            }
        }
        return result;
    }

    private static AfterSelect awaitAfterSelect(Host host) {
        for (int check = 1; check <= AFTER_SELECT_CHECKS; check++) {
            host.sleep(AFTER_SELECT_POLL_MS);
            ImageSearchResultData start = host.locate(TemplatesEnum.PETS_CHEST_START);
            if (start != null && start.isFound()) {
                return new AfterSelect(start, false);
            }
            ImageSearchResultData noAttempts = host.locate(TemplatesEnum.PETS_CHEST_ATTEMPT);
            if (noAttempts != null && noAttempts.isFound()) {
                return new AfterSelect(null, true);
            }
        }
        return new AfterSelect(null, false);
    }
}
