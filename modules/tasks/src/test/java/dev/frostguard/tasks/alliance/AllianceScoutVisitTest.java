package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.alliance.AllianceScoutVisit.Card;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Confirmed;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Entry;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Outcome;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Result;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Window;

class AllianceScoutVisitTest {

    private static final ScoutTarget FIRST = new ScoutTarget(512, 640, "First");
    private static final ScoutTarget SECOND = new ScoutTarget(498, 655, "Second");

    private static final int FC5 = 35;

    private FakeGame game;

    @BeforeEach
    void setUp() {
        game = new FakeGame();
    }

    @Test
    void sendsOneScoutToEachCity() {
        Result result = AllianceScoutVisit.run(game, List.of(FIRST, SECOND), FC5);

        assertNull(result.stopReason());
        assertEquals(List.of(new Entry(FIRST, Outcome.SENT), new Entry(SECOND, Outcome.SENT)), result.entries());
        assertEquals(List.of(FIRST, SECOND), game.confirmed);
        assertEquals(result.entries(), game.settled);
    }

    @Test
    void skipsCitiesItCannotScoutAndGoesOn() {
        Map<Card, Outcome> skipped = Map.of(Card.CLOSED, Outcome.NOT_THERE, Card.OTHER_POSITION, Outcome.NOT_THERE,
                Card.OTHER_ALLIANCE, Outcome.OTHER_ALLIANCE, Card.SCOUT_INACTIVE, Outcome.NOT_OFFERED);
        skipped.forEach((card, outcome) -> {
            game = new FakeGame();
            game.cards.put(FIRST, card);

            Result result = AllianceScoutVisit.run(game, List.of(FIRST, SECOND), FC5);

            assertEquals(List.of(new Entry(FIRST, outcome), new Entry(SECOND, Outcome.SENT)), result.entries());
            assertEquals(List.of(SECOND), game.scoutTaps, "Scout must not be tapped for " + card);
        });
    }

    @Test
    void recordsAShieldedCityWithoutConfirmingAnything() {
        game.windows.put(FIRST, Window.SHIELDED);

        Result result = AllianceScoutVisit.run(game, List.of(FIRST, SECOND), FC5);

        assertEquals(List.of(FIRST), result.with(Outcome.SHIELDED));
        assertEquals(List.of(SECOND), game.confirmed);
    }

    @Test
    void doesNotReportAScoutWhenItsWindowNeverOpened() {
        game.windows.put(FIRST, Window.CLOSED);

        Result result = AllianceScoutVisit.run(game, List.of(FIRST), FC5);

        assertEquals(List.of(new Entry(FIRST, Outcome.UNREADABLE)), result.entries());
        assertTrue(game.confirmed.isEmpty());
    }

    @Test
    void stopsBeforePayingAnythingButANormalAmountOfMeat() {
        for (int price : new int[] {-1, AllianceScoutVisit.MAX_MEAT + 1}) {
            game = new FakeGame();
            game.price = price;

            Result result = AllianceScoutVisit.run(game, List.of(FIRST, SECOND), FC5);

            assertTrue(result.stopReason().contains("meat"));
            assertTrue(result.entries().isEmpty());
            assertTrue(game.confirmed.isEmpty());
        }
    }

    @Test
    void sparesCitiesBelowTheMinimumFurnace() {
        game.price = 34_000;
        Result below = AllianceScoutVisit.run(game, List.of(FIRST, SECOND), FC5);

        assertEquals(List.of(FIRST, SECOND), below.with(Outcome.BELOW_MINIMUM_FURNACE));
        assertTrue(game.confirmed.isEmpty());

        game.price = 35_000;
        assertEquals(List.of(FIRST), AllianceScoutVisit.run(game, List.of(FIRST), FC5).with(Outcome.SENT));
    }

    @Test
    void stopsWithoutRecordingAScoutItCouldNotConfirm() {
        game.answers.add(Confirmed.UNKNOWN);

        Result result = AllianceScoutVisit.run(game, List.of(FIRST, SECOND), FC5);

        assertTrue(result.stopReason().contains("could not be confirmed"));
        assertTrue(result.entries().isEmpty());
        assertEquals(List.of(FIRST), game.confirmed);
    }

    @Test
    void triesACityAgainWhenTheSlotsFilledUp() {
        game.answers.add(Confirmed.SLOTS_FULL);

        Result result = AllianceScoutVisit.run(game, List.of(FIRST), FC5);

        assertEquals(List.of(new Entry(FIRST, Outcome.SENT)), result.entries());
        assertEquals(List.of(FIRST, FIRST), game.confirmed);
    }

    @Test
    void givesUpWhenTheSlotsKeepFillingUp() {
        for (int i = 0; i < 10; i++) {
            game.answers.add(Confirmed.SLOTS_FULL);
        }

        Result result = AllianceScoutVisit.run(game, List.of(FIRST), FC5);

        assertTrue(result.stopReason().contains("slots kept filling up"));
        assertEquals(AllianceScoutVisit.ATTEMPTS_PER_CITY, game.confirmed.size());
    }

    @Test
    void waitsForASlotAndStopsWhenNoneComesBack() {
        game.busySlotChecks = 5;
        assertEquals(1, AllianceScoutVisit.run(game, List.of(FIRST), FC5).with(Outcome.SENT).size());

        game = new FakeGame();
        game.busySlotChecks = Integer.MAX_VALUE;
        Result result = AllianceScoutVisit.run(game, List.of(FIRST), FC5);

        assertTrue(result.stopReason().contains("No march slot"));
        assertTrue(game.scoutTaps.isEmpty());
    }

    @Test
    void stopsWhenAHostileMarchApproaches() {
        game.threatAfterScouts = 1;

        Result result = AllianceScoutVisit.run(game, List.of(FIRST, SECOND), FC5);

        assertTrue(result.stopReason().contains("hostile march"));
        assertEquals(List.of(new Entry(FIRST, Outcome.SENT)), result.entries());
    }

    @Test
    void stopsWhenTheMapDoesNotMoveToTheCity() {
        game.mapMoves = false;

        Result result = AllianceScoutVisit.run(game, List.of(FIRST), FC5);

        assertTrue(result.stopReason().contains("did not move"));
        assertTrue(game.scoutTaps.isEmpty());
    }

    private static final class FakeGame implements AllianceScoutVisit.Host {
        final Map<ScoutTarget, Card> cards = new HashMap<>();
        final Map<ScoutTarget, Window> windows = new HashMap<>();
        final List<Confirmed> answers = new ArrayList<>();
        final List<ScoutTarget> scoutTaps = new ArrayList<>();
        final List<ScoutTarget> confirmed = new ArrayList<>();
        final List<Entry> settled = new ArrayList<>();
        int price = 40_000;
        int busySlotChecks;
        int threatAfterScouts = Integer.MAX_VALUE;
        boolean mapMoves = true;
        private ScoutTarget position;
        private boolean cardOpen;
        private boolean windowOpen;
        private Confirmed answer = Confirmed.UNKNOWN;

        @Override
        public boolean moveMapTo(ScoutTarget target) {
            position = target;
            return mapMoves;
        }

        @Override
        public boolean isUnderThreat() {
            return confirmed.size() >= threatAfterScouts;
        }

        @Override
        public void openCity() {
            cardOpen = true;
        }

        @Override
        public Card card(ScoutTarget target) {
            return cardOpen ? cards.getOrDefault(position, Card.SCOUT_READY) : Card.CLOSED;
        }

        @Override
        public void tapScout() {
            scoutTaps.add(position);
            windowOpen = true;
        }

        @Override
        public Window window(ScoutTarget target) {
            return windowOpen ? windows.getOrDefault(position, Window.SCOUT) : Window.CLOSED;
        }

        @Override
        public int meatPrice() {
            return price;
        }

        @Override
        public void confirmScout() {
            confirmed.add(position);
            answer = answers.isEmpty() ? Confirmed.MAP : answers.remove(0);
        }

        @Override
        public Confirmed confirmed() {
            return answer;
        }

        @Override
        public boolean hasFreeSlot() {
            return busySlotChecks-- <= 0;
        }

        @Override
        public boolean returnToMap() {
            cardOpen = false;
            windowOpen = false;
            return true;
        }

        @Override
        public void sleep(long millis) {
            // Time does not pass in the fake game.
        }

        @Override
        public void settled(Entry entry) {
            settled.add(entry);
        }
    }
}
