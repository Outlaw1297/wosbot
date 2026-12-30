package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;

class ProfileSwitchWaitTest {

    private static final LocalDateTime RESET = LocalDateTime.of(2026, 12, 31, 0, 0);
    private static final LocalDateTime DUE = RESET.minusHours(10);
    private static final Duration WAIT = Duration.ofMinutes(15);

    @Test
    void aRoutineTaskWaitsAndAnUrgentOneDoesNot() {
        assertEquals(DUE.plusMinutes(15), readyAt(TpDailyTaskEnum.STOREHOUSE_CHEST, DUE, WAIT));
        assertEquals(DUE.plusMinutes(15), readyAt(TpDailyTaskEnum.ALLIANCE_AUTOJOIN, DUE, WAIT),
                "one activation lasts eight hours");

        for (TpDailyTaskEnum urgent : new TpDailyTaskEnum[] {TpDailyTaskEnum.INITIALIZE, TpDailyTaskEnum.BEAR_TRAP,
                TpDailyTaskEnum.EVENT_POLAR_TERROR,
                TpDailyTaskEnum.CITY_SHIELD_MAINTAIN, TpDailyTaskEnum.CUSTOM_TASK}) {
            assertEquals(DUE, readyAt(urgent, DUE, WAIT), urgent.name());
        }
    }

    @Test
    void nothingWaitsWithoutTheSetting() {
        assertEquals(DUE, readyAt(TpDailyTaskEnum.STOREHOUSE_CHEST, DUE, Duration.ZERO));
        assertEquals(Duration.ZERO, ProfileSwitchWait.ofMinutes(null));
        assertEquals(Duration.ZERO, ProfileSwitchWait.ofMinutes(-5));
        assertEquals(Duration.ofMinutes(60), ProfileSwitchWait.ofMinutes(500));
    }

    @Test
    void noWaitReachesIntoTheLastStretchBeforeTheDailyReset() {
        assertEquals(RESET.minusMinutes(15), readyAt(TpDailyTaskEnum.ARENA, RESET.minusMinutes(30), WAIT));
        assertEquals(RESET.minusMinutes(15), readyAt(TpDailyTaskEnum.ARENA, RESET.minusMinutes(20), WAIT));
        assertEquals(RESET.minusMinutes(10), readyAt(TpDailyTaskEnum.ARENA, RESET.minusMinutes(10), WAIT));
    }

    private static LocalDateTime readyAt(TpDailyTaskEnum task, LocalDateTime due, Duration wait) {
        return ProfileSwitchWait.readyAt(task, due, wait, RESET);
    }
}
