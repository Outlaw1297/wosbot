package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.BearTrapChoiceEnum;
import dev.frostguard.engine.schedule.BearTrapPlanner.Account;
import dev.frostguard.engine.schedule.BearTrapPlanner.Choice;
import dev.frostguard.engine.schedule.BearTrapPlanner.Occurrence;
import dev.frostguard.engine.schedule.BearTrapPlanner.Reason;
import dev.frostguard.engine.schedule.BearTrapPlanner.State;

class BearTrapPlannerTest {

    private static final Instant TRAP_2 = Instant.parse("2027-01-01T02:30:00Z");
    private static final Instant TRAP_1 = Instant.parse("2027-01-01T19:00:00Z");
    private static final Instant BEFORE = TRAP_2.minus(Duration.ofHours(5));
    private static final Map<Integer, Instant> ANCHORS = Map.of(1, TRAP_1, 2, TRAP_2);

    @Test
    void fallbackWaitsForTheSelectedTrapAndAutoTakesTheSoonest() {
        assertEquals(new Choice(one(0), Reason.PREFERRED), choose(BearTrapChoiceEnum.FALLBACK, State.EMPTY, BEFORE));
        assertEquals(new Choice(two(0), Reason.SOONEST), choose(BearTrapChoiceEnum.AUTO, State.EMPTY, BEFORE));
        assertEquals(new Choice(one(0), Reason.SELECTED), choose(BearTrapChoiceEnum.SELECTED, State.EMPTY, BEFORE));
    }

    @Test
    void accountsBeyondCapacityFallBackAndThoseWhoPreferATrapGoFirst() {
        List<Account> accounts = List.of(
                account(1, BearTrapChoiceEnum.FALLBACK, 1, State.EMPTY),
                account(2, BearTrapChoiceEnum.FALLBACK, 1, State.EMPTY),
                account(3, BearTrapChoiceEnum.FALLBACK, 1, State.EMPTY),
                account(4, BearTrapChoiceEnum.FALLBACK, 2, State.EMPTY),
                account(5, BearTrapChoiceEnum.SELECTED, 1, State.EMPTY));
        Map<Long, Choice> plan = BearTrapPlanner.plan(accounts, 2, BEFORE);

        assertEquals(new Choice(one(0), Reason.PREFERRED), plan.get(1L));
        assertEquals(new Choice(two(0), Reason.PREFERRED), plan.get(4L));
        assertEquals(new Choice(two(0), Reason.OVERFLOW), plan.get(2L));
        assertEquals(new Choice(one(0), Reason.NO_ROOM), plan.get(3L));
    }

    @Test
    void autoMovesOnWhenTheSoonestTrapIsFull() {
        Map<Long, Choice> plan = BearTrapPlanner.plan(List.of(
                account(1, BearTrapChoiceEnum.SELECTED, 2, State.EMPTY),
                account(2, BearTrapChoiceEnum.AUTO, 1, State.EMPTY)), 1, BEFORE);
        assertEquals(new Choice(one(0), Reason.SOONEST), plan.get(2L));
    }

    @Test
    void aMissedTrapFallsBackToTheNextOtherOne() {
        State planned = new State(null, one(0), null);
        Instant after = one(0).end().plusSeconds(60);
        assertEquals(new Choice(two(1), Reason.AFTER_MISS), choose(BearTrapChoiceEnum.FALLBACK, planned, after));

        State remembered = new State(null, two(1), one(0));
        assertEquals(new Choice(two(1), Reason.AFTER_MISS), choose(BearTrapChoiceEnum.FALLBACK, remembered, after));

        Instant afterBoth = two(1).end().plusSeconds(60);
        assertEquals(new Choice(one(1), Reason.PREFERRED),
                choose(BearTrapChoiceEnum.FALLBACK, remembered, afterBoth), "then the selected trap again");
    }

    @Test
    void theLockHoldsFor48HoursFromTheTrapsStart() {
        State played = new State(one(0), one(0), null);
        Instant after = one(0).end().plusSeconds(60);
        assertEquals(new Choice(one(1), Reason.PREFERRED), choose(BearTrapChoiceEnum.FALLBACK, played, after));
        assertEquals(new Choice(one(1), Reason.SOONEST), choose(BearTrapChoiceEnum.AUTO, played, after));
        assertFalse(played.allows(two(1)));
        assertTrue(played.allows(one(1)));
        assertEquals(new Choice(one(0), Reason.LOCKED),
                choose(BearTrapChoiceEnum.AUTO, played, TRAP_1.plusSeconds(600)));
    }

    @Test
    void afterAFallbackTheModesDifferOnWaiting() {
        State played = new State(two(0), two(0), null);
        Instant after = two(0).end().plusSeconds(60);
        assertEquals(new Choice(one(1), Reason.PREFERRED), choose(BearTrapChoiceEnum.FALLBACK, played, after));
        assertEquals(new Choice(two(1), Reason.SOONEST), choose(BearTrapChoiceEnum.AUTO, played, after));
    }

    @Test
    void aPlannedAccountKeepsItsTrapOnceItIsNear() {
        State planned = new State(null, one(0), null);
        List<Account> accounts = List.of(account(1, BearTrapChoiceEnum.SELECTED, 1, State.EMPTY),
                account(2, BearTrapChoiceEnum.FALLBACK, 1, planned));
        assertEquals(new Choice(one(0), Reason.PLANNED),
                BearTrapPlanner.plan(accounts, 1, TRAP_1.minusSeconds(1800)).get(2L));
        assertEquals(Reason.OVERFLOW, BearTrapPlanner.plan(accounts, 1, BEFORE).get(2L).reason());
    }

    @Test
    void nobodyNewIsSentToATrapNearItsEnd() {
        assertEquals(one(0), choose(BearTrapChoiceEnum.AUTO, State.EMPTY, TRAP_2.plus(Duration.ofMinutes(25)))
                .occurrence());
    }

    @Test
    void withoutBothTimersTheSelectedTrapIsUsed() {
        Account account = new Account(1, "e", BearTrapChoiceEnum.AUTO, 1, Map.of(1, TRAP_1), State.EMPTY);
        assertEquals(Reason.SELECTED, BearTrapPlanner.plan(List.of(account), 5, BEFORE).get(1L).reason());
    }

    @Test
    void capacityGrowsWithTheSlots() {
        assertEquals(9, BearTrapPlanner.capacity(1, true));
        assertEquals(18, BearTrapPlanner.capacity(2, true));
        assertEquals(22, BearTrapPlanner.capacity(4, true));
        assertTrue(BearTrapPlanner.capacity(5, false) > BearTrapPlanner.capacity(5, true));
    }

    @Test
    void stateSurvivesSavingAndIgnoresDamage() {
        State state = new State(one(0), two(1), null);
        assertEquals(state, State.parse(state.format()));
        assertEquals(State.EMPTY, State.parse(null));
        assertEquals(State.EMPTY, State.parse("lock=3@2027-01-01T00:00:00Z;planned=1@soon;junk"));
    }

    @Test
    void fourteenAccountsFitOnFourSlots() {
        List<Account> accounts = new ArrayList<>();
        for (long id = 1; id <= 14; id++) {
            accounts.add(account(id, BearTrapChoiceEnum.FALLBACK, 1, State.EMPTY));
        }
        assertTrue(BearTrapPlanner.plan(accounts, BearTrapPlanner.capacity(4, true), BEFORE).values().stream()
                .allMatch(choice -> choice.reason() == Reason.PREFERRED));
        assertEquals(5, BearTrapPlanner.plan(accounts, BearTrapPlanner.capacity(1, true), BEFORE).values().stream()
                .filter(choice -> choice.reason() == Reason.OVERFLOW).count());
    }

    private static Choice choose(BearTrapChoiceEnum mode, State state, Instant now) {
        return BearTrapPlanner.plan(List.of(account(1, mode, 1, state)), 10, now).get(1L);
    }

    private static Account account(long id, BearTrapChoiceEnum mode, int preferred, State state) {
        return new Account(id, "e" + id, mode, preferred, ANCHORS, state);
    }

    private static Occurrence one(int cycle) {
        return new Occurrence(1, TRAP_1.plus(BearTrapPlanner.CYCLE.multipliedBy(cycle)));
    }

    private static Occurrence two(int cycle) {
        return new Occurrence(2, TRAP_2.plus(BearTrapPlanner.CYCLE.multipliedBy(cycle)));
    }
}
