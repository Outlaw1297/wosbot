package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;

class PetAdventureLaunchTest {

    private static final ImageSearchResultData CHEST = ImageSearchResultData.hit(180, 360, 95);
    private static final ImageSearchResultData SELECT = ImageSearchResultData.hit(360, 1050, 99);
    private static final ImageSearchResultData START = ImageSearchResultData.hit(361, 1160, 96);

    @Test
    void waitsForAPetPickerThatOpensLate() {
        FakeGame game = new FakeGame();
        game.pickerOpensAfterMs = 1_800;

        PetAdventureLaunch.Result result = launch(game);

        assertEquals(PetAdventureLaunch.Outcome.STARTED, result.outcome());
        assertEquals(1, game.selectTaps);
        assertEquals(1, game.startTaps);
        assertEquals(PetAdventureLaunch.STAMINA_PER_CHEST, game.staminaSpent);
    }

    @Test
    void repeatsASelectTapThatLeftTheTreasureSheetOpen() {
        FakeGame game = new FakeGame();
        game.ignoredSelectTaps = 1;

        PetAdventureLaunch.Result result = launch(game);

        assertEquals(PetAdventureLaunch.Outcome.STARTED, result.outcome());
        assertEquals(2, game.selectTaps);
        assertEquals(1, game.startTaps);
    }

    @Test
    void seesTheBriefNoAttemptsMessage() {
        FakeGame game = new FakeGame();
        game.ignoredSelectTaps = Integer.MAX_VALUE;
        game.noAttemptsFromMs = 700;
        game.noAttemptsUntilMs = 1_300;

        PetAdventureLaunch.Result result = launch(game);

        assertEquals(PetAdventureLaunch.Outcome.NO_ATTEMPTS, result.outcome());
        assertEquals(1, game.selectTaps);
        assertEquals(0, game.staminaSpent);
    }

    @Test
    void anUnansweredSelectStaysUnknownAfterTwoTapsAndSpendsNothing() {
        FakeGame game = new FakeGame();
        game.ignoredSelectTaps = Integer.MAX_VALUE;

        PetAdventureLaunch.Result result = launch(game);

        assertEquals(PetAdventureLaunch.Outcome.UNKNOWN, result.outcome());
        assertFalse(result.unverified());
        assertEquals(2, game.selectTaps);
        assertEquals(0, game.startTaps);
        assertEquals(0, game.staminaSpent);
    }

    @Test
    void anAbsentRowIsCheckedAgainInTwoHoursButNotPastTheReset() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 24, 6, 36);

        assertEquals(now.plusHours(2),
                PetAdventureChestRoutine.absentRowRecheck(now, LocalDateTime.of(2026, 12, 24, 17, 0)));
        assertEquals(LocalDateTime.of(2026, 12, 24, 7, 0),
                PetAdventureChestRoutine.absentRowRecheck(now, LocalDateTime.of(2026, 12, 24, 7, 0)));
    }

    private static PetAdventureLaunch.Result launch(FakeGame game) {
        return PetAdventureLaunch.startIdleChest(game, TemplatesEnum.PETS_CHEST_RED);
    }

    /** Replays the screens around Select Pet on a clock that only sleeps advance. */
    private static final class FakeGame implements PetAdventureLaunch.Host {
        private long pickerOpensAfterMs = 100;
        private int ignoredSelectTaps;
        private long noAttemptsFromMs = Long.MAX_VALUE;
        private long noAttemptsUntilMs = Long.MAX_VALUE;

        private long clock;
        private long acceptedSelectAt = -1;
        private long firstSelectAt = -1;
        private int selectTaps;
        private int startTaps;
        private int staminaSpent;

        @Override
        public List<ImageSearchResultData> locateAll(TemplatesEnum template, SearchConfig config) {
            return template == TemplatesEnum.PETS_CHEST_RED ? List.of(CHEST) : new ArrayList<>();
        }

        @Override
        public ImageSearchResultData locate(TemplatesEnum template) {
            boolean pickerOpen = acceptedSelectAt >= 0 && clock - acceptedSelectAt >= pickerOpensAfterMs;
            return switch (template) {
                case PETS_CHEST_SELECT -> pickerOpen ? ImageSearchResultData.miss() : SELECT;
                case PETS_CHEST_START -> pickerOpen && startTaps == 0 ? START : ImageSearchResultData.miss();
                case PETS_CHEST_IN_ADVENTURE -> startTaps > 0 ? START : ImageSearchResultData.miss();
                case PETS_CHEST_ATTEMPT -> firstSelectAt >= 0
                        && clock - firstSelectAt >= noAttemptsFromMs
                        && clock - firstSelectAt < noAttemptsUntilMs ? SELECT : ImageSearchResultData.miss();
                default -> ImageSearchResultData.miss();
            };
        }

        @Override
        public void tap(ImageSearchResultData hit) {
            if (hit == START) {
                startTaps++;
                return;
            }
            selectTaps++;
            if (firstSelectAt < 0) {
                firstSelectAt = clock;
            }
            if (selectTaps > ignoredSelectTaps) {
                acceptedSelectAt = clock;
            }
        }

        @Override
        public void tapControl(PointData point) {
        }

        @Override
        public void sleep(long millis) {
            clock += millis;
        }

        @Override
        public void subtractStamina(int amount) {
            staminaSpent += amount;
        }

        @Override
        public void info(String message) {
        }

        @Override
        public String readPetPowerHint() {
            return "";
        }
    }
}
