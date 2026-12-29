package dev.frostguard.tasks.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.tasks.economy.LabyrinthShopVisit.Outcome;
import dev.frostguard.tasks.economy.LabyrinthShopVisit.Result;
import dev.frostguard.vision.convert.GameTimeUtils;

class LabyrinthShopRoutineTest {

    @BeforeAll
    static void createTestWorkspace() throws IOException {
        Files.createDirectories(WorkspacePaths.current().root());
    }

    @Test
    void staysOffUntilTheOperatorEnablesIt() {
        assertEquals("false", ConfigurationKeyEnum.BOOL_LABYRINTH_SHOP.getDefaultValue());
    }

    @Test
    void aShopThatDoesNotOpenRetriesSoonThenWaitsForTheDailyReset() {
        TestRoutine routine = new TestRoutine();
        LocalDateTime before = LocalDateTime.now();

        routine.execute();
        assertFalse(routine.scheduledTime().isBefore(before.plusMinutes(30)));
        assertTrue(routine.scheduledTime().isBefore(before.plusMinutes(32)));

        routine.execute();
        assertEquals(GameTimeUtils.dailyResetTime().plusMinutes(1), routine.scheduledTime());
        assertEquals(List.of("unverified", "unverified"), routine.snapshots);
    }

    @Test
    void aCompleteWeekWaitsForTheWeeklyResetWithoutAFrame() {
        TestRoutine routine = new TestRoutine();

        routine.finish(new Result(Outcome.WEEK_COMPLETE, "sold out"));

        assertEquals(GameTimeUtils.nextWeekStart().plusMinutes(1), routine.scheduledTime());
        assertEquals(List.of(), routine.snapshots);
    }

    @Test
    void readsOnlyPlainAmounts() {
        assertEquals(114_364, LabyrinthShopRoutine.parseAmount("114,364"));
        assertNull(LabyrinthShopRoutine.parseAmount(""));
        assertNull(LabyrinthShopRoutine.parseAmount(null));
        assertNull(LabyrinthShopRoutine.parseAmount("2,5OO"));
    }

    private static final class TestRoutine extends LabyrinthShopRoutine {
        private final List<String> snapshots = new ArrayList<>();

        private TestRoutine() {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L), TpDailyTaskEnum.SHOP_LABYRINTH);
        }

        @Override
        boolean openLabyrinthShop() {
            return false;
        }

        @Override
        String snapshot(String type) {
            snapshots.add(type);
            return super.snapshot(type);
        }

        @Override
        protected void sleepTask(long millis) {
            // Keep schedule verification fast.
        }

        private LocalDateTime scheduledTime() {
            return scheduledTime;
        }
    }
}
