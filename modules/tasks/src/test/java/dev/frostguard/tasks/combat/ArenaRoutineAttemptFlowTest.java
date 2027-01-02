package dev.frostguard.tasks.combat;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArenaRoutineAttemptFlowTest {

    @Test
    void skipsRefreshAfterDefeatWhenLastAttemptWasConsumed() {
        assertFalse(ArenaRoutine.shouldRefreshAfterDefeat(0));
    }

    @Test
    void keepsRefreshAfterDefeatWhenAnotherAttemptRemains() {
        assertTrue(ArenaRoutine.shouldRefreshAfterDefeat(1));
    }

    @Test
    void readsDailyChallengesPhraseAndRejectsAClippedDigit() {
        assertEquals(5, ArenaRoutine.parseDailyChallengesRemaining("Daily challenges: 5"));
        assertEquals(5, ArenaRoutine.parseDailyChallengesRemaining("5"));
        assertEquals(75, ArenaRoutine.parseDailyChallengesRemaining("75"));
        assertFalse(ArenaRoutine.plausibleChallengeCount(75));
        assertTrue(ArenaRoutine.plausibleChallengeCount(5));
        assertNull(ArenaRoutine.parseDailyChallengesRemaining("ae"));
        assertNull(ArenaRoutine.parseDailyChallengesRemaining(""));
    }

    @Test
    void collectsTheChestOnlyAfterFiveDailyChallenges() {
        assertFalse(ArenaRoutine.dailyChallengeChestReady(5, 0));
        assertFalse(ArenaRoutine.dailyChallengeChestReady(2, 1));
        assertTrue(ArenaRoutine.dailyChallengeChestReady(2, 2));
        assertTrue(ArenaRoutine.dailyChallengeChestReady(0, 0));
        assertTrue(ArenaRoutine.dailyChallengeChestReady(5, 5));
        assertFalse(ArenaRoutine.dailyChallengeChestReady(null, 4));
        assertTrue(ArenaRoutine.dailyChallengeChestReady(null, 5));
        assertEquals(0, ArenaRoutine.parseDailyChestProgress("0/5"));
        assertEquals(5, ArenaRoutine.parseDailyChestProgress("Daily Challenges 5/5"));
        assertNull(ArenaRoutine.parseDailyChestProgress("ae"));
    }

    @Test
    void exemptsGuardNamesOnlyBeforeTheFirstBattleOfTheArenaWeek() {
        assertTrue(ArenaRoutine.looksLikeGuard("VeteranGuard"));
        assertTrue(ArenaRoutine.looksLikeGuard("Elite Guard"));
        assertTrue(ArenaRoutine.looksLikeGuard("Common Guard"));
        assertFalse(ArenaRoutine.looksLikeGuard("[ABC] Player"));
        assertTrue(ArenaRoutine.guardAvoidanceExempt("Veteran Guard", true));
        assertFalse(ArenaRoutine.guardAvoidanceExempt("Veteran Guard", false));
        assertFalse(ArenaRoutine.guardAvoidanceExempt("Player", true));

        ZonedDateTime tuesday = ZonedDateTime.of(2026, 11, 10, 20, 0, 0, 0, ZoneOffset.UTC);
        Instant weekStart = ArenaRoutine.arenaWeekStart(tuesday).toInstant();
        assertEquals(ZonedDateTime.of(2026, 11, 9, 0, 0, 0, 0, ZoneOffset.UTC),
                ArenaRoutine.arenaWeekStart(tuesday));
        assertFalse(ArenaRoutine.battleRecordedThisArenaWeek(Instant.parse("2026-11-08T23:00:00Z"), weekStart));
        assertTrue(ArenaRoutine.battleRecordedThisArenaWeek(Instant.parse("2026-11-09T00:00:00Z"), weekStart));
        assertFalse(ArenaRoutine.battleRecordedThisArenaWeek(null, weekStart));
    }

    @Test
    void rejectsClippedServerReadsAgainstAFourDigitProfileServer() {
        assertEquals("1163", ArenaRoutine.parseArenaServer("# 1163", "1160"));
        assertEquals("1161", ArenaRoutine.parseArenaServer("#1161", "1160"));
        assertNull(ArenaRoutine.parseArenaServer("#116", "1160"));
        assertNull(ArenaRoutine.parseArenaServer("#574", "4576"));
        assertNull(ArenaRoutine.parseArenaServer("#45745", "4576"));
        assertNull(ArenaRoutine.parseArenaServer("#16", "1160"));
        assertNull(ArenaRoutine.parseArenaServer("6", "1160"));
        assertNull(ArenaRoutine.parseArenaServer("#", "1160"));
        assertEquals("116", ArenaRoutine.parseArenaServer("#116", "116"));
    }

    @Test
    void recoversAllianceTagsWhenTheOpeningBracketIsMisread() {
        assertEquals("DCK", ArenaRoutine.recoverAllianceTag("iDCK]Zzze"));
        assertEquals("PNC", ArenaRoutine.recoverAllianceTag("lpnc]PoppySeeds"));
        assertEquals("ITC", ArenaRoutine.recoverAllianceTag("lItc]Naic"));
        assertEquals("DCK", ArenaRoutine.recoverAllianceTag("[DCK]Player"));
        assertNull(ArenaRoutine.recoverAllianceTag("Common Guard"));
    }

    @Test
    void retriesUnusedArenaAttemptsLaterTheSameDay() {
        ZonedDateTime afternoon = ZonedDateTime.of(2026, 12, 31, 3, 18, 0, 0, ZoneOffset.UTC);
        ZonedDateTime retry = ArenaRoutine.nextArenaScheduleUtc(afternoon, "01:00", true);

        assertEquals(afternoon.plusMinutes(30).truncatedTo(ChronoUnit.MINUTES), retry);
        assertEquals(afternoon.toLocalDate(), retry.toLocalDate());
    }

    @Test
    void schedulesTomorrowWhenASameDayRetryWouldPassTheArenaCutoff() {
        ZonedDateTime late = ZonedDateTime.of(2026, 12, 31, 23, 40, 0, 0, ZoneOffset.UTC);
        ZonedDateTime next = ArenaRoutine.nextArenaScheduleUtc(late, "01:00", true);

        assertEquals(ZonedDateTime.of(2027, 1, 1, 1, 0, 0, 0, ZoneOffset.UTC), next);
    }

    @Test
    void schedulesTomorrowAfterAFinishedArenaVisit() {
        ZonedDateTime afternoon = ZonedDateTime.of(2026, 12, 31, 3, 18, 0, 0, ZoneOffset.UTC);

        assertEquals(
                ZonedDateTime.of(2027, 1, 1, 1, 0, 0, 0, ZoneOffset.UTC),
                ArenaRoutine.nextArenaScheduleUtc(afternoon, "01:00", false));
    }
}
