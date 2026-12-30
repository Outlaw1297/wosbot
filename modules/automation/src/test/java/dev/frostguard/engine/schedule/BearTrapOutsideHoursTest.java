package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;

/** A trap on a Friday noon for an account that plays 22:00 to 05:00. */
class BearTrapOutsideHoursTest {

    private static final LocalDateTime TRAP = LocalDateTime.of(2027, 1, 15, 12, 0);
    /** 10 minutes of preparation and 8 minutes of lead, which taking turns includes. */
    private static final LocalDateTime ARRIVAL = TRAP.minusMinutes(18);
    private static final LocalDateTime NIGHT = TRAP.withHour(22);

    private final AccountDescriptor account = new AccountDescriptor(6L, "Night player", "0", true, 50L, 30L);

    @BeforeEach
    void playsAtNight() {
        account.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING, "22:00-05:00");
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_OUTSIDE_HOURS_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING,
                DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm").format(
                        TRAP.atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneOffset.UTC)));
    }

    @Test
    void opensFromTheArrivalUntilTheTrapEnds() {
        assertEquals(Optional.of(ARRIVAL), BearTrapOutsideHours.nextOpening(account, TRAP.withHour(6)));
        assertFalse(BearTrapOutsideHours.visitOpen(account, ARRIVAL.minusSeconds(1)));
        assertTrue(BearTrapOutsideHours.visitOpen(account, ARRIVAL));
        assertTrue(BearTrapOutsideHours.visitOpen(account, TRAP.minusMinutes(10)));
        assertTrue(BearTrapOutsideHours.visitOpen(account, TRAP.plusMinutes(29)));
        assertFalse(BearTrapOutsideHours.visitOpen(account, TRAP.plusMinutes(30).plusSeconds(1)));
        assertEquals(Optional.of(NIGHT), BearTrapOutsideHours.nextOpening(account, TRAP.plusMinutes(31)));
    }

    @Test
    void opensAgainForTheTrapTwoDaysLater() {
        account.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKEND_STRING, "23:00-05:00");

        assertTrue(BearTrapOutsideHours.visitOpen(account, TRAP.plusDays(2)));
        assertFalse(BearTrapOutsideHours.visitOpen(account, TRAP.plusDays(1)));
    }

    @Test
    void otherTasksWaitForTheHours() {
        assertTrue(BearTrapOutsideHours.nextOpening(account, TpDailyTaskEnum.INITIALIZE, TRAP).isEmpty());
        assertTrue(BearTrapOutsideHours.nextOpening(account, TpDailyTaskEnum.BEAR_TRAP, TRAP).isEmpty());
        assertEquals(Optional.of(NIGHT),
                BearTrapOutsideHours.nextOpening(account, TpDailyTaskEnum.GATHER_RESOURCES, TRAP));
    }

    @Test
    void needsBothTheSettingAndBearTrap() {
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_OUTSIDE_HOURS_BOOL, false);
        assertEquals(Optional.of(NIGHT), BearTrapOutsideHours.nextOpening(account, TRAP));

        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_OUTSIDE_HOURS_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, false);
        assertEquals(Optional.of(NIGHT), BearTrapOutsideHours.nextOpening(account, TRAP));
    }

    @Test
    void aTrapInsideTheHoursIsNoVisit() {
        account.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING, "08:00-23:00");

        assertTrue(BearTrapOutsideHours.nextOpening(account, TRAP).isEmpty());
        assertFalse(BearTrapOutsideHours.visitOpen(account, TRAP), "it takes a normal emulator slot");
    }

    @Test
    void withoutATrapTimeOnlyTheHoursCount() {
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING, "");

        assertEquals(Optional.of(NIGHT), BearTrapOutsideHours.nextOpening(account, TRAP));
    }
}
