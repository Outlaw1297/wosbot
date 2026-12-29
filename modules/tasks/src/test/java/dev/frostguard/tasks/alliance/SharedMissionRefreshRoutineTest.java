package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.engine.helper.NavigationHelper.EventMenuOpenResult;
import dev.frostguard.tasks.alliance.SharedMissionVisit.Outcome;
import dev.frostguard.tasks.alliance.SharedMissionVisit.Result;
import dev.frostguard.vision.convert.GameTimeUtils;

class SharedMissionRefreshRoutineTest {

    @BeforeAll
    static void createTestWorkspace() throws IOException {
        Files.createDirectories(WorkspacePaths.current().root());
    }

    @Test
    void isOffAndSelectsNothingByDefault() {
        assertEquals("false", ConfigurationKeyEnum.MOBILIZATION_REFRESH_SHARED_BOOL.getDefaultValue());
        for (SharedMissionGroup group : SharedMissionGroup.values()) {
            assertEquals("false", group.setting().getDefaultValue(), group.name());
        }
        assertEquals(Set.of(), new TestRoutine().unwantedGroups());
    }

    @Test
    void withoutASelectionItWaitsForTheNextDayWithoutOpeningTheGame() {
        TestRoutine routine = new TestRoutine();

        routine.execute();

        assertEquals(GameTimeUtils.dailyResetTime(), routine.scheduledTime());
        assertEquals(List.of(), routine.snapshots);
    }

    @Test
    void readsTheSelectedGroups() {
        TestRoutine routine = new TestRoutine();
        routine.select(SharedMissionGroup.GEMS, SharedMissionGroup.PURCHASES);

        assertEquals(EnumSet.of(SharedMissionGroup.GEMS, SharedMissionGroup.PURCHASES), routine.unwantedGroups());
    }

    @Test
    void anUnconfirmedScreenIsRetriedSoonAndKeepsAFrame() {
        TestRoutine routine = new TestRoutine();
        Result unverified = new Result(Outcome.UNVERIFIED, 0, "test");

        assertMinutesAhead(5, routine, unverified);
        assertMinutesAhead(5, routine, unverified);
        assertMinutesAhead(31, routine, unverified);
        assertEquals(List.of("unverified", "unverified", "unverified"), routine.snapshots);

        assertMinutesAhead(31, routine, new Result(Outcome.CHECKED, 0, "test"));
        assertMinutesAhead(5, routine, unverified);
    }

    @Test
    void aCharacterBelowR4WaitsForTheNextDay() {
        TestRoutine routine = new TestRoutine();

        routine.finish(new Result(Outcome.NOT_ALLOWED, 0, "test"));

        assertEquals(GameTimeUtils.dailyResetTime().plusMinutes(1), routine.scheduledTime());
        assertEquals(List.of("no-refresh-button"), routine.snapshots);
    }

    @Test
    void aMissedTabIsLookedForAgainBeforeTheEventCountsAsInactive() {
        TestRoutine routine = new TestRoutine();

        assertMinutesAhead(5, routine, EventMenuOpenResult.TAB_ABSENT);
        assertMinutesAhead(5, routine, EventMenuOpenResult.TAB_ABSENT);
        routine.respondToMenu(EventMenuOpenResult.TAB_ABSENT);
        assertEquals(GameTimeUtils.dailyResetTime(), routine.scheduledTime());
        assertEquals(List.of("tab-not-found", "tab-not-found", "tab-not-found"), routine.snapshots);

        assertMinutesAhead(5, routine, EventMenuOpenResult.TAB_ABSENT);
    }

    @Test
    void findingTheTabStartsTheCountOfMissesAgain() {
        TestRoutine routine = new TestRoutine();

        routine.respondToMenu(EventMenuOpenResult.TAB_ABSENT);
        routine.respondToMenu(EventMenuOpenResult.TAB_ABSENT);
        routine.respondToMenu(EventMenuOpenResult.REACHED);

        assertMinutesAhead(5, routine, EventMenuOpenResult.TAB_ABSENT);
        assertMinutesAhead(5, routine, EventMenuOpenResult.TAB_ABSENT);
    }

    @Test
    void aClosedPanelIsRetriedSoonAndKeepsAFrame() {
        TestRoutine routine = new TestRoutine();

        assertMinutesAhead(5, routine, EventMenuOpenResult.PANEL_CLOSED);
        assertEquals(List.of("event-panel"), routine.snapshots);
    }

    @Test
    void anIncompleteSearchNeverCountsAsAnEndedEvent() {
        TestRoutine routine = new TestRoutine();

        assertMinutesAhead(5, routine, EventMenuOpenResult.SEARCH_INCOMPLETE);
        assertMinutesAhead(5, routine, EventMenuOpenResult.SEARCH_INCOMPLETE);
        assertMinutesAhead(31, routine, EventMenuOpenResult.SEARCH_INCOMPLETE);
        assertMinutesAhead(31, routine, EventMenuOpenResult.SEARCH_INCOMPLETE);
        assertEquals(List.of("event-navigation", "event-navigation", "event-navigation", "event-navigation"),
                routine.snapshots);

        routine.respondToMenu(EventMenuOpenResult.REACHED);
        assertMinutesAhead(5, routine, EventMenuOpenResult.SEARCH_INCOMPLETE);
    }

    @Test
    void theFinalRankingsAreWaitedOut() {
        TestRoutine routine = new TestRoutine();
        LocalDateTime now = LocalDateTime.now();

        routine.waitOutRankings(new MobilizationScreen.RankingsDisplay(3_600), now);
        assertEquals(now.plusHours(1).plusMinutes(1), routine.scheduledTime());

        routine.waitOutRankings(new MobilizationScreen.RankingsDisplay(-1), now);
        assertEquals(GameTimeUtils.dailyResetTime(), routine.scheduledTime());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Use 1,800m of Speedups for Construction (Gem Speedups excluded)|SPEEDUPS",
            "Use 7,200m of Speedups for Troop Training/Promotion (Gem Speedups excluded)|SPEEDUPS",
            "Get 7,200 Chief Charm Points|CHIEF_GEAR_AND_CHARMS",
            "Use 100 Fire Crystals|FIRE_CRYSTALS",
            "Reach a total ofGems 500|GEMS",
            "Train/Promote up 120,000 Troop Power|TROOP_TRAINING",
            "Use 10 Mythic Hero Shard(s) (General Shards excluded)|HERO_SHARDS"
    })
    void namesTheGroupFromTheMostSpecificWords(String description, SharedMissionGroup expected) {
        assertEquals(Optional.of(expected), SharedMissionGroup.of(description));
    }

    @Test
    void doesNotGuessAnUnknownGroup() {
        assertEquals(Optional.empty(), SharedMissionGroup.of(null));
        assertEquals(Optional.empty(), SharedMissionGroup.of(""));
        assertEquals(Optional.empty(), SharedMissionGroup.of("Complete 5 Expeditions"));
        assertEquals(Optional.empty(), SharedMissionGroup.of("Generate 5 Generals (Gen 6)"));
    }

    private static void assertMinutesAhead(int minutes, TestRoutine routine, Result result) {
        LocalDateTime before = LocalDateTime.now();
        routine.finish(result);
        assertAbout(before.plusMinutes(minutes), routine.scheduledTime());
    }

    private static void assertMinutesAhead(int minutes, TestRoutine routine, EventMenuOpenResult opened) {
        LocalDateTime before = LocalDateTime.now();
        routine.respondToMenu(opened);
        assertAbout(before.plusMinutes(minutes), routine.scheduledTime());
    }

    private static void assertAbout(LocalDateTime expected, LocalDateTime actual) {
        assertFalse(actual.isBefore(expected), () -> actual + " is before " + expected);
        assertTrue(actual.isBefore(expected.plusMinutes(1)), () -> actual + " is long after " + expected);
    }

    private static final class TestRoutine extends SharedMissionRefreshRoutine {
        private final List<String> snapshots = new ArrayList<>();

        private TestRoutine() {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L),
                    TpDailyTaskEnum.ALLIANCE_MOBILIZATION_REFRESH);
        }

        private void select(SharedMissionGroup... groups) {
            for (SharedMissionGroup group : groups) {
                profile.setConfig(group.setting(), true);
            }
        }

        @Override
        String snapshot(String type) {
            snapshots.add(type);
            return super.snapshot(type);
        }

        private LocalDateTime scheduledTime() {
            return scheduledTime;
        }
    }
}
