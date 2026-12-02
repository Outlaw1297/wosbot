package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class TaskQueueBuildingUpgradePriorityTest {

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @Test
    void aDueBuildingUpgradeRunsBeforeOlderTasks() {
        AccountDescriptor profile = new AccountDescriptor(1L, "upgrade-priority", "0", true, 50L, 0L);
        TaskQueue queue = new TaskQueue(profile);
        LocalDateTime now = LocalDateTime.now();
        queue.enqueue(scheduled(profile, TpDailyTaskEnum.BEAR_TRAP, now.minusHours(5)));
        queue.enqueue(scheduled(profile, TpDailyTaskEnum.ARENA, now.minusHours(4)));
        queue.enqueue(scheduled(profile, TpDailyTaskEnum.BEAST_HUNTING, now.minusHours(3)));
        queue.enqueue(scheduled(profile, TpDailyTaskEnum.CITY_UPGRADE_PRIORITISE_FURNACE, now.minusHours(1)));
        queue.enqueue(scheduled(profile, TpDailyTaskEnum.CITY_UPGRADE_FURNACE, now.minusMinutes(30)));
        queue.enqueue(scheduled(profile, TpDailyTaskEnum.SKIP_TUTORIAL, now.minusMinutes(10)));
        queue.enqueue(scheduled(profile, TpDailyTaskEnum.INITIALIZE, now.minusMinutes(1)));

        assertEquals(TpDailyTaskEnum.INITIALIZE, queue.selectNextTask().getTpTask());
        assertEquals(TpDailyTaskEnum.SKIP_TUTORIAL, queue.selectNextTask().getTpTask());
        assertEquals(TpDailyTaskEnum.CITY_UPGRADE_PRIORITISE_FURNACE, queue.selectNextTask().getTpTask());
        assertEquals(TpDailyTaskEnum.CITY_UPGRADE_FURNACE, queue.selectNextTask().getTpTask());
        assertEquals(TpDailyTaskEnum.BEAR_TRAP, queue.selectNextTask().getTpTask());
    }

    private static DelayedTask scheduled(AccountDescriptor profile, TpDailyTaskEnum type, LocalDateTime when) {
        return new ScheduledTask(profile, type, when);
    }

    private static final class ScheduledTask extends DelayedTask {

        private ScheduledTask(AccountDescriptor profile, TpDailyTaskEnum type, LocalDateTime when) {
            super(profile, type);
            reschedule(when);
        }

        @Override
        protected void execute() {
        }
    }
}
