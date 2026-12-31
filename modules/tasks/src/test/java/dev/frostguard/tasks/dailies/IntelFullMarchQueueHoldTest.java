package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.MarchSlotState;
import dev.frostguard.api.domain.MarchSlotStatus;
import dev.frostguard.api.domain.PointData;

class IntelFullMarchQueueHoldTest {

    private static final String POPUP = "March Queue popup confirmed that no slot is available";

    @Test
    void schedulesTheNextRunWhenTheFirstGatherEnds() {
        RecordingIntel routine = routine(9401L);
        LocalDateTime now = LocalDateTime.now();

        routine.holdBeasts(now, POPUP, () -> List.of(
                new MarchSlotState(1, MarchSlotStatus.GATHERING, Duration.ofMinutes(25)),
                new MarchSlotState(2, MarchSlotStatus.GATHERING, Duration.ofHours(3))));

        assertFalse(routine.shouldProcessBeastsFlow());
        assertFalse(routine.awaitHeldBeasts(now));
        assertScheduled(routine, now.plusMinutes(25));
        assertEquals(List.of(), routine.waits);
    }

    @Test
    void anUnreadableQueueFallsBackToFiveMinutes() {
        RecordingIntel routine = routine(9402L);
        LocalDateTime now = LocalDateTime.now();

        routine.holdBeasts(now, POPUP, List::of);

        assertFalse(routine.awaitHeldBeasts(now));
        assertScheduled(routine, now.plusMinutes(5));
    }

    @Test
    void waitsInTheVisitForItsOwnBeastMarch() {
        RecordingIntel routine = routine(9403L);
        LocalDateTime original = routine.getScheduled();
        LocalDateTime now = LocalDateTime.now();
        routine.recordBeastReturn(now.plusSeconds(20));

        routine.holdBeasts(now, POPUP, () -> fail("the own beast return is already known"));

        assertFalse(routine.shouldProcessBeastsFlow());
        assertTrue(routine.awaitHeldBeasts(now));
        assertEquals(List.of(25_001L), routine.waits);
        assertEquals(original, routine.getScheduled());
    }

    @Test
    void stopsWaitingInTheVisitAfterTheBound() {
        RecordingIntel routine = routine(9404L);
        LocalDateTime now = LocalDateTime.now();
        routine.recordBeastReturn(now.plusSeconds(20));
        for (int i = 0; i < IntelMarchAvailabilityPolicy.MAX_IN_VISIT_WAITS; i++) {
            routine.holdBeasts(now, POPUP, List::of);
            assertTrue(routine.awaitHeldBeasts(now));
        }

        routine.holdBeasts(now, POPUP, List::of);

        assertFalse(routine.awaitHeldBeasts(now));
        assertEquals(IntelMarchAvailabilityPolicy.MAX_IN_VISIT_WAITS, routine.waits.size());
        assertScheduled(routine, now.plusMinutes(1));
    }

    @Test
    void leavesWhenItsOwnBeastIsTooFarAway() {
        RecordingIntel routine = routine(9405L);
        LocalDateTime now = LocalDateTime.now();
        routine.recordBeastReturn(now.plusMinutes(3));

        routine.holdBeasts(now, POPUP, List::of);

        assertFalse(routine.awaitHeldBeasts(now));
        assertScheduled(routine, now.plusMinutes(3));
        assertEquals(List.of(), routine.waits);
    }

    @Test
    void continuesWhenTheHoldAlreadyEnded() {
        RecordingIntel routine = routine(9406L);
        LocalDateTime original = routine.getScheduled();
        LocalDateTime now = LocalDateTime.now();
        routine.recordBeastReturn(now.plusSeconds(10));
        routine.holdBeasts(now, POPUP, List::of);

        assertTrue(routine.awaitHeldBeasts(now.plusSeconds(30)));

        assertEquals(List.of(), routine.waits);
        assertEquals(original, routine.getScheduled());
    }

    @Test
    void theBeastBlockedByTheFullQueueCanBeTriedAgain() {
        IntelTriedMarkers tried = new IntelTriedMarkers();
        ImageSearchResultData sent = ImageSearchResultData.hit(100, 400, 95);
        ImageSearchResultData blocked = ImageSearchResultData.hit(400, 700, 95);
        tried.mark(sent.getPoint());
        tried.mark(blocked.getPoint());

        tried.release(new PointData(402, 701));

        assertEquals(blocked, tried.firstUntouched(List.of(sent, blocked)));
        assertTrue(tried.contains(sent.getPoint()));
    }

    @Test
    void deployMissWhileItsOwnBeastIsOutWaitsForThatMarch() {
        RecordingIntel routine = routine(9407L);
        LocalDateTime original = routine.getScheduled();
        LocalDateTime attackedAt = LocalDateTime.now();
        LocalDateTime now = attackedAt.plusSeconds(8);
        routine.recordBeastReturn(attackedAt.plusSeconds(20));

        assertTrue(routine.recoverDeployMiss(new PointData(300, 500), attackedAt, now, "Marching 5/6"));

        assertFalse(routine.shouldProcessBeastsFlow());
        assertTrue(routine.awaitHeldBeasts(now));
        assertEquals(List.of(17_001L), routine.waits);
        assertEquals(original, routine.getScheduled());
    }

    @Test
    void deployMissWhoseOwnBeastReturnedDuringThePollWaitsBriefly() {
        RecordingIntel routine = routine(9408L);
        LocalDateTime attackedAt = LocalDateTime.now();
        LocalDateTime now = attackedAt.plusSeconds(8);
        routine.recordBeastReturn(attackedAt.plusSeconds(1));

        assertTrue(routine.recoverDeployMiss(new PointData(300, 500), attackedAt, now, "Marching 4/6"));

        assertTrue(routine.awaitHeldBeasts(now));
        assertEquals(List.of(5_001L), routine.waits);
    }

    @Test
    void unexplainedDeployMissIsRetriedOnlyOncePerVisit() {
        RecordingIntel routine = routine(9409L);
        LocalDateTime original = routine.getScheduled();
        LocalDateTime now = LocalDateTime.now();

        assertTrue(routine.recoverDeployMiss(new PointData(300, 500), now, now, "Marching 5/6"));
        assertFalse(routine.recoverDeployMiss(new PointData(300, 500), now, now, "Marching 5/6"));

        assertEquals(List.of(), routine.waits);
        assertEquals(original, routine.getScheduled());
    }

    @Test
    void deployMissWaitsShareTheInVisitBound() {
        RecordingIntel routine = routine(9410L);
        LocalDateTime now = LocalDateTime.now();
        routine.recordBeastReturn(now.plusSeconds(20));
        for (int i = 0; i < IntelMarchAvailabilityPolicy.MAX_IN_VISIT_WAITS; i++) {
            assertTrue(routine.recoverDeployMiss(new PointData(300, 500), now, now, "Marching 5/6"));
            assertTrue(routine.awaitHeldBeasts(now));
        }

        assertTrue(routine.recoverDeployMiss(new PointData(300, 500), now, now, "Marching 5/6"));
        assertFalse(routine.recoverDeployMiss(new PointData(300, 500), now, now, "Marching 5/6"));
        assertEquals(IntelMarchAvailabilityPolicy.MAX_IN_VISIT_WAITS, routine.waits.size());
    }

    @Test
    void injectionsWaitWhileABeastIsBeingDeployed() {
        RecordingIntel routine = routine(9411L);
        assertTrue(routine.acceptsInjections());

        routine.handleBeast(ImageSearchResultData.hit(300, 500, 95));

        assertEquals(false, routine.acceptsDuringDeploy);
        assertTrue(routine.acceptsInjections());
    }

    private static void assertScheduled(IntelligenceRoutine routine, LocalDateTime expected) {
        assertTrue(Duration.between(expected, routine.getScheduled()).abs().compareTo(Duration.ofSeconds(5)) < 0,
                () -> "expected " + expected + " but was " + routine.getScheduled());
    }

    private static RecordingIntel routine(long profileId) {
        return new RecordingIntel(new AccountDescriptor(profileId, "Test", "0", true, 1L, 30L));
    }

    private static final class RecordingIntel extends IntelligenceRoutine {
        private final List<Long> waits = new ArrayList<>();
        private Boolean acceptsDuringDeploy;

        @Override
        void deployBeast(ImageSearchResultData beast) {
            acceptsDuringDeploy = acceptsInjections();
        }

        private RecordingIntel(AccountDescriptor profile) {
            super(profile, TpDailyTaskEnum.INTEL);
        }

        @Override
        protected void sleepTask(long millis) {
            waits.add(millis);
        }
    }
}
