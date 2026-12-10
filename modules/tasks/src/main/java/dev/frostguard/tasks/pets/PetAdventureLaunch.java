package dev.frostguard.tasks.pets;

import java.util.List;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;

/**
 * Starts one idle Pet Adventure chest. Scheduling and leaving the overlay
 * stay with the caller.
 */
final class PetAdventureLaunch {

    static final int STAMINA_PER_CHEST = 10;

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
        UNKNOWN
    }

    record Result(Outcome outcome, String reason, String snapshotType, boolean unverified) {
        static Result of(Outcome outcome) {
            return new Result(outcome, "", "", false);
        }

        static Result unknown(String reason, String snapshotType) {
            return new Result(Outcome.UNKNOWN, reason, snapshotType, false);
        }

        static Result unverified(String reason) {
            return new Result(Outcome.UNKNOWN, reason, "start-outcome", true);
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

        /** OCR of the Select Pet power-requirement strip; empty when unavailable. */
        String readPetPowerHint();

        /** OCR of the "In Adventure" subtitle on the treasure-spot overlay; empty when unavailable. */
        default String readInAdventureSubtitle() {
            return "";
        }
    }

    private PetAdventureLaunch() {
    }

    static Result startFirstIdle(Host host) {
        for (TemplatesEnum chest : CHEST_PRIORITY) {
            Result result = startIdleChest(host, chest);
            if (result.outcome() != Outcome.NOT_FOUND) {
                return result;
            }
        }
        return Result.of(Outcome.NOT_FOUND);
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

        host.tap(selectButton);
        host.sleep(500);

        ImageSearchResultData startButton = host.locate(TemplatesEnum.PETS_CHEST_START);
        if (startButton != null && startButton.isFound()) {
            host.tap(startButton);
            host.sleep(1000);
            ImageSearchResultData startStillVisible = host.locate(TemplatesEnum.PETS_CHEST_START);
            if (startStillVisible != null && startStillVisible.isFound()) {
                return Result.unknown(
                        "Start control remained visible after the tap", "start-unconfirmed");
            }
            ImageSearchResultData inAdventure = host.locate(TemplatesEnum.PETS_CHEST_IN_ADVENTURE);
            if (PetAdventureDecisions.inAdventureOverlay(inAdventure)
                    || PetAdventureDecisions.inAdventureSubtitle(host.readInAdventureSubtitle())) {
                host.subtractStamina(STAMINA_PER_CHEST);
                host.info("Started " + chestTemplate + " adventure (consumed "
                        + STAMINA_PER_CHEST + " stamina)");
                return Result.of(Outcome.STARTED);
            }
            return Result.unverified(
                    "Start tap was sent but the adventure state was not confirmed");
        }

        ImageSearchResultData noAttempts = host.locate(TemplatesEnum.PETS_CHEST_ATTEMPT);
        if (noAttempts != null && noAttempts.isFound()) {
            return Result.of(Outcome.NO_ATTEMPTS);
        }
        if (PetAdventureDecisions.insufficientPetPower(host.readPetPowerHint())) {
            host.info("Pet Adventure blocked: insufficient pet power for " + chestTemplate);
            return Result.of(Outcome.INSUFFICIENT_POWER);
        }
        return Result.unknown(
                "neither Start nor No Attempts was detected for " + chestTemplate, "start-status");
    }
}
