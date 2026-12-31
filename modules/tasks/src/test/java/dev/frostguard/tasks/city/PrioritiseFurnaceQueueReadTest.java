package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.tasks.city.PrioritiseFurnaceRoutine.QueueMood;
import dev.frostguard.tasks.city.PrioritiseFurnaceRoutine.QueueReadout;
import dev.frostguard.tasks.city.PrioritiseFurnaceRoutine.QueueSnapshot;

class PrioritiseFurnaceQueueReadTest {

    @Test
    void readsTheQueuesFromTheOpenedCitySidebar() {
        Probe routine = new Probe(true);
        routine.reads.add(queues(QueueMood.IDLE, QueueMood.NOT_PURCHASED));

        List<QueueReadout> result = routine.readBuildingQueues();

        assertEquals(QueueMood.IDLE, result.get(0).state().status());
        assertEquals(List.of("open", "read"), routine.steps);
        assertTrue(routine.warnings.isEmpty());
    }

    @Test
    void reopensTheSidebarOnceWithoutWarningWhenTheSecondReadWorks() {
        Probe routine = new Probe(true, true);
        routine.reads.add(queues(QueueMood.UNKNOWN, QueueMood.UNKNOWN));
        routine.reads.add(queues(QueueMood.IDLE, QueueMood.NOT_PURCHASED));

        List<QueueReadout> result = routine.readBuildingQueues();

        assertEquals(QueueMood.IDLE, result.get(0).state().status());
        assertEquals(List.of("open", "read", "close", "open", "read"), routine.steps);
        assertTrue(routine.warnings.isEmpty());
    }

    @Test
    void retriesASidebarThatDidNotOpen() {
        Probe routine = new Probe(false, true);
        routine.reads.add(queues(QueueMood.IDLE, QueueMood.IDLE));

        List<QueueReadout> result = routine.readBuildingQueues();

        assertEquals(2, result.size());
        assertEquals(List.of("open", "close", "open", "read"), routine.steps);
        assertTrue(routine.warnings.isEmpty());
    }

    @Test
    void warnsOncePerQueueThatStaysUnknown() {
        Probe routine = new Probe(true, true);
        routine.reads.add(queues(QueueMood.UNKNOWN, QueueMood.UNKNOWN));
        routine.reads.add(queues(QueueMood.UNKNOWN, QueueMood.UNKNOWN));

        List<QueueReadout> result = routine.readBuildingQueues();

        assertEquals(QueueMood.UNKNOWN, result.get(1).state().status());
        assertEquals(List.of("open", "read", "close", "open", "read"), routine.steps);
        assertEquals(2, routine.warnings.size());
    }

    @Test
    void warnsWhenTheSidebarNeverOpens() {
        Probe routine = new Probe(false, false);

        assertTrue(routine.readBuildingQueues().isEmpty());

        assertEquals(List.of("open", "close", "open"), routine.steps);
        assertEquals(1, routine.warnings.size());
    }

    @Test
    void keepsAPartialReadAndReportsOnlyTheUnknownQueue() {
        Probe routine = new Probe(true);
        routine.reads.add(queues(QueueMood.UNKNOWN, QueueMood.IDLE));

        routine.readBuildingQueues();

        assertEquals(List.of("open", "read"), routine.steps);
        assertEquals(1, routine.warnings.size());
    }

    private static List<QueueReadout> queues(QueueMood first, QueueMood second) {
        return List.of(
                new QueueReadout(1, null, new QueueSnapshot(first, null)),
                new QueueReadout(2, null, new QueueSnapshot(second, null)));
    }

    private static final class Probe extends PrioritiseFurnaceRoutine {
        private final Deque<Boolean> opens = new ArrayDeque<>();
        private final Deque<List<QueueReadout>> reads = new ArrayDeque<>();
        private final List<String> steps = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();

        private Probe(Boolean... opens) {
            super(new AccountDescriptor(1L, "FurnaceTest", "1", true, 1L, 30L),
                    TpDailyTaskEnum.CITY_UPGRADE_PRIORITISE_FURNACE);
            this.opens.addAll(List.of(opens));
        }

        @Override
        boolean openCitySidebar() {
            steps.add("open");
            return opens.removeFirst();
        }

        @Override
        void closeCitySidebar() {
            steps.add("close");
        }

        @Override
        List<QueueReadout> inspectAllQueues() {
            steps.add("read");
            return reads.removeFirst();
        }

        @Override
        public void logInfo(String message) {
        }

        @Override
        public void logWarning(String message) {
            warnings.add(message);
        }
    }
}
