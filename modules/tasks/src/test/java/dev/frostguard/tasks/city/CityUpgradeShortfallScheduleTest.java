package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class CityUpgradeShortfallScheduleTest {

    @Test
    void standaloneFurnaceTaskFollowsCityUpgradeWhenBothAreEnabled() {
        FurnaceProbe routine = new FurnaceProbe(true);
        LocalDateTime cityUpgrade = LocalDateTime.now().plusHours(6);
        routine.cityUpgradeNext = cityUpgrade;

        routine.execute();

        assertEquals(0, routine.visits);
        assertEquals(cityUpgrade.plusMinutes(5), routine.next);
    }

    @Test
    void standaloneFurnaceTaskStillRunsWhenCityUpgradeIsOff() {
        FurnaceProbe routine = new FurnaceProbe(false);

        routine.execute();

        assertEquals(1, routine.visits);
    }

    @Test
    void followingADueOrUnknownCityUpgradeWaitsFiveMinutes() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 29, 12, 0);

        assertEquals(now.plusMinutes(5), CityUpgradeSchedule.followCityUpgrade(now, now.minusHours(1)));
        assertEquals(now.plusMinutes(5), CityUpgradeSchedule.followCityUpgrade(now, null));
    }

    @Test
    void resourceShortfallParksAsInformationWithItsReason() {
        UpgradeProbe routine = new UpgradeProbe();
        LocalDateTime parkUntil = LocalDateTime.of(2026, 12, 29, 18, 0);

        routine.parkForResourceShortfall(parkUntil, "Obtain more has no Replenish All control");

        assertEquals(parkUntil, routine.next);
        assertTrue(routine.warnings.isEmpty());
        assertTrue(routine.infos.get(0).contains("no Replenish All control"));
    }

    private static final class FurnaceProbe extends PrioritiseFurnaceRoutine {
        private LocalDateTime cityUpgradeNext;
        private LocalDateTime next;
        private int visits;

        private FurnaceProbe(boolean cityUpgrade) {
            super(profile(cityUpgrade), TpDailyTaskEnum.CITY_UPGRADE_PRIORITISE_FURNACE);
        }

        private static AccountDescriptor profile(boolean cityUpgrade) {
            AccountDescriptor profile = new AccountDescriptor(1L, "FurnaceTest", "1", true, 1L, 30L);
            profile.setConfig(ConfigurationKeyEnum.CITY_UPGRADE_FURNACE_BOOL, cityUpgrade);
            return profile;
        }

        @Override
        LocalDateTime cityUpgradeNextRun() {
            return cityUpgradeNext;
        }

        @Override
        FurnaceUpgradeHandoff.Outcome attemptFurnaceUpgrade() {
            visits++;
            return FurnaceUpgradeHandoff.Outcome.WAIT;
        }

        @Override
        public void reschedule(LocalDateTime nextExecutionTime) {
            next = nextExecutionTime;
        }

        @Override
        public void logInfo(String message) {
        }
    }

    private static final class UpgradeProbe extends UpgradeBuildingsRoutine {
        private final List<String> infos = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private LocalDateTime next;

        private UpgradeProbe() {
            super(new AccountDescriptor(1L, "UpgradeTest", "1", true, 1L, 30L),
                    TpDailyTaskEnum.CITY_UPGRADE_FURNACE);
        }

        @Override
        public void reschedule(LocalDateTime nextExecutionTime) {
            next = nextExecutionTime;
        }

        @Override
        public void logInfo(String message) {
            infos.add(message);
        }

        @Override
        public void logWarning(String message) {
            warnings.add(message);
        }
    }
}
