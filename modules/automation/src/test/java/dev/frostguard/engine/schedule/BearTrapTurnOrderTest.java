package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class BearTrapTurnOrderTest {

    private static final long FIRST = 2L;
    private static final long SECOND = 3L;
    private static final List<Long> BOTH = List.of(FIRST, SECOND);
    private static final Instant PREPARATION = Instant.parse("2026-12-27T03:50:00Z");
    private static final Instant ACTIVATION = PREPARATION.plusSeconds(600);
    private static final BearTrapTurnOrder.Event EVENT =
            new BearTrapTurnOrder.Event(PREPARATION, ACTIVATION, ACTIVATION.plusSeconds(1800));

    private final BearTrapTurnOrder order = new BearTrapTurnOrder();

    @Test
    void passesTheTurnBackAndForth() {
        assertEquals(Optional.of(FIRST), holder(BOTH, ACTIVATION));
        play(FIRST, ACTIVATION.plusSeconds(10));
        order.finish(FIRST, BOTH, ACTIVATION.plusSeconds(90));
        assertEquals(Optional.of(SECOND), holder(BOTH, ACTIVATION.plusSeconds(91)));
        play(SECOND, ACTIVATION.plusSeconds(130));
        order.finish(SECOND, BOTH, ACTIVATION.plusSeconds(220));
        assertEquals(Optional.of(FIRST), holder(BOTH, ACTIVATION.plusSeconds(221)));
        assertFalse(order.wasPassedOver(FIRST));
        assertFalse(order.wasPassedOver(SECOND));
    }

    @Test
    void anEarlyArrivalDoesNotLoseTheTurnBeforePreparationStarts() {
        assertEquals(Optional.of(FIRST), holder(BOTH, PREPARATION.minusSeconds(480)));
        assertEquals(Optional.of(FIRST), holder(BOTH, PREPARATION.plusSeconds(179)));
        assertEquals(Optional.of(SECOND), holder(BOTH, PREPARATION.plusSeconds(181)));
    }

    @Test
    void aStuckSignInLosesTheTurnAndTheSecondOneSitsOutTheEvent() {
        holder(BOTH, ACTIVATION);
        play(FIRST, ACTIVATION);
        order.finish(FIRST, BOTH, ACTIVATION.plusSeconds(60));

        assertEquals(Optional.of(SECOND), holder(BOTH, ACTIVATION.plusSeconds(239)));
        assertEquals(Optional.of(FIRST), holder(BOTH, ACTIVATION.plusSeconds(241)));
        assertTrue(order.wasPassedOver(SECOND));

        order.begin(FIRST, ACTIVATION.plusSeconds(280));
        order.finish(FIRST, BOTH, ACTIVATION.plusSeconds(340));
        assertEquals(Optional.of(SECOND), holder(BOTH, ACTIVATION.plusSeconds(341)));
        assertFalse(order.wasPassedOver(SECOND), "a new turn is a new chance");
        assertEquals(Optional.of(FIRST), holder(BOTH, ACTIVATION.plusSeconds(521)));

        order.begin(FIRST, ACTIVATION.plusSeconds(560));
        order.finish(FIRST, BOTH, ACTIVATION.plusSeconds(620));
        assertEquals(Optional.of(FIRST), holder(BOTH, ACTIVATION.plusSeconds(621)));
        assertEquals(Optional.of(SECOND), holder(List.of(SECOND), ACTIVATION.plusSeconds(622)),
                "the only account left still plays");
    }

    @Test
    void aTurnThatStopsReportingIsTakenAway() {
        holder(BOTH, ACTIVATION);
        play(FIRST, ACTIVATION);
        assertEquals(Optional.of(FIRST), holder(BOTH, ACTIVATION.plusSeconds(210)));
        assertEquals(Optional.of(SECOND), holder(BOTH, ACTIVATION.plusSeconds(211)));
        assertTrue(order.wasPassedOver(FIRST));
    }

    @Test
    void aSingleAccountKeepsTheTrapForTheWholeEvent() {
        List<Long> alone = List.of(FIRST);
        holder(alone, ACTIVATION);
        play(FIRST, ACTIVATION);
        for (int second = 0; second < 1800; second += 10) {
            assertEquals(Optional.of(FIRST), holder(alone, ACTIVATION.plusSeconds(second)));
            assertFalse(order.wasPassedOver(FIRST));
        }
    }

    @Test
    void waitingForTheTrapToOpenDoesNotUseUpTheTurn() {
        holder(BOTH, PREPARATION);
        play(FIRST, PREPARATION.plusSeconds(60));
        assertEquals(Optional.of(FIRST), holder(BOTH, ACTIVATION.plusSeconds(209)));
    }

    @Test
    void remembersTheRallyOfAnAccountThatIsSignedOut() {
        holder(BOTH, ACTIVATION);
        play(FIRST, ACTIVATION);
        order.rallyOut(FIRST, ACTIVATION.plusSeconds(360));
        order.finish(FIRST, BOTH, ACTIVATION.plusSeconds(90));

        assertTrue(order.ownRallyOut(FIRST, ACTIVATION.plusSeconds(359)));
        assertFalse(order.ownRallyOut(FIRST, ACTIVATION.plusSeconds(360)));
        assertEquals(Duration.ofSeconds(60), order.untilRallyBack(FIRST, ACTIVATION.plusSeconds(300)));
        assertEquals(Duration.ZERO, order.untilRallyBack(FIRST, ACTIVATION.plusSeconds(400)));
        assertEquals(Duration.ZERO, order.untilRallyBack(SECOND, ACTIVATION.plusSeconds(100)));
        assertFalse(order.ownRallyOut(SECOND, ACTIVATION.plusSeconds(100)));
    }

    @Test
    void theNextTrapStartsCleanButStillResumesTheOtherAccountsTasks() {
        holder(BOTH, ACTIVATION);
        play(FIRST, ACTIVATION);
        order.rallyOut(FIRST, ACTIVATION.plusSeconds(999_999));

        Instant next = ACTIVATION.plusSeconds(2 * 86_400);
        order.holder(BOTH, new BearTrapTurnOrder.Event(next.minusSeconds(600), next, next.plusSeconds(1800)), next);

        assertFalse(order.isPrepared(FIRST));
        assertFalse(order.ownRallyOut(FIRST, next));
        assertTrue(order.leave(FIRST));
        assertFalse(order.leave(FIRST));
        assertFalse(order.leave(SECOND));
    }

    private Optional<Long> holder(List<Long> ready, Instant now) {
        return order.holder(ready, EVENT, now);
    }

    private void play(long account, Instant now) {
        order.begin(account, now);
        order.prepared(account, now);
    }
}
