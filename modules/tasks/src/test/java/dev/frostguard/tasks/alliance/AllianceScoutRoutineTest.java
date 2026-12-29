package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.Event;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.Order;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.State;

class AllianceScoutRoutineTest {

    private static final Order ORDER = new Order("ABC", 35, List.of(new ScoutTarget(100, 200, "City")));

    private static final class TestRoutine extends AllianceScoutRoutine {
        private final RuntimeException failure = new IllegalStateException("emulator gone");
        private int scoutingRuns;

        private TestRoutine(long profileId) {
            super(new AccountDescriptor(profileId, "Test", "1", true, 1L, 30L), TpDailyTaskEnum.ALLIANCE_SCOUT);
        }

        @Override
        void scout(Order order) {
            scoutingRuns++;
            throw failure;
        }

        private LocalDateTime scheduledTime() {
            return scheduledTime;
        }
    }

    @BeforeAll
    static void createTestWorkspace() throws IOException {
        Files.createDirectories(WorkspacePaths.current().root());
    }

    private static List<Event> eventsOf(long profileId) {
        List<Event> events = new CopyOnWriteArrayList<>();
        AllianceScoutRuns.addListener(event -> {
            if (event.profileId() == profileId) {
                events.add(event);
            }
        });
        return events;
    }

    @Test
    void doesNothingWithoutAnOrder() {
        List<Event> events = eventsOf(901L);
        TestRoutine routine = new TestRoutine(901L);

        routine.execute();

        assertEquals(0, routine.scoutingRuns);
        assertFalse(routine.isRecurring());
        assertTrue(events.isEmpty());
    }

    @Test
    void anInterruptedRunIsReportedAndNeverRepeatsOnItsOwn() {
        List<Event> events = eventsOf(902L);
        TestRoutine routine = new TestRoutine(902L);
        LocalDateTime scheduled = routine.scheduledTime();
        AllianceScoutRuns.order(902L, ORDER);

        assertSame(routine.failure, assertThrows(IllegalStateException.class, routine::execute));
        routine.execute();

        assertEquals(1, routine.scoutingRuns);
        assertFalse(routine.isRecurring());
        assertEquals(scheduled, routine.scheduledTime());
        assertEquals(1, events.size());
        assertEquals(State.FAILED, events.get(0).state());
        assertNull(events.get(0).file());
    }

    @Test
    void anOrderBelongsToOneProfile() {
        AllianceScoutRuns.order(903L, ORDER);

        assertTrue(AllianceScoutRuns.take(904L).isEmpty());
        assertEquals(ORDER, AllianceScoutRuns.take(903L).orElseThrow());
        assertTrue(AllianceScoutRuns.take(903L).isEmpty());
    }

    @Test
    void blamesAShieldOnlyWhenTheNumbersMatch() {
        assertEquals("Raised a shield before the scout arrived", AllianceScoutRoutine.causeOfMissing(true, 2, 2));
        assertEquals("Scout sent, no report found", AllianceScoutRoutine.causeOfMissing(true, 2, 1));
        assertEquals("Scout sent, mail could not be opened", AllianceScoutRoutine.causeOfMissing(false, 2, 2));
    }
}
