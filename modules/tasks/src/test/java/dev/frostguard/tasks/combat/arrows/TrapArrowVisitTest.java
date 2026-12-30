package dev.frostguard.tasks.combat.arrows;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.combat.arrows.TrapArrowScreen.Enhancement;
import dev.frostguard.tasks.combat.arrows.TrapArrowVisit.Result;
import dev.frostguard.tasks.combat.arrows.TrapArrowVisit.UnexpectedScreenException;

class TrapArrowVisitTest {

    @Test
    void givesEverythingToTheFirstTrapWithRoom() {
        Game game = new Game(65, 500, 500);

        assertEquals(new Result(65, 0, null), TrapArrowVisit.run(game, 1));
        assertEquals(List.of("select 1", "contribute 1"), game.steps);
    }

    @Test
    void startsWithTheTrapTheAccountFightsAt() {
        Game game = new Game(65, 500, 500);

        TrapArrowVisit.run(game, 2);

        assertEquals(List.of("select 2", "contribute 2"), game.steps);
    }

    @Test
    void neverContributesToAFullTrap() {
        Game oneFull = new Game(36, 0, 500);
        assertEquals(new Result(36, 0, null), TrapArrowVisit.run(oneFull, 1));
        assertEquals(List.of("select 1", "select 2", "contribute 2"), oneFull.steps);

        Game bothFull = new Game(36, 0, 0);
        assertEquals(new Result(0, 36, null), TrapArrowVisit.run(bothFull, 1));
        assertEquals(List.of("select 1", "select 2"), bothFull.steps);
    }

    @Test
    void theSecondTrapGetsWhatTheFirstHasNoRoomFor() {
        Game game = new Game(65, 20, 500);

        assertEquals(new Result(65, 0, null), TrapArrowVisit.run(game, 1));
        assertEquals(List.of("select 1", "contribute 1", "select 2", "contribute 2"), game.steps);
    }

    @Test
    void neverTapsContributeWithoutArrows() {
        Game game = new Game(0, 500, 500);

        assertEquals(new Result(0, 0, null), TrapArrowVisit.run(game, 1));
        assertEquals(List.of("select 1"), game.steps);
    }

    @Test
    void keepsGoingWhenOneRoundGivesOnlySomeArrowsButNotForever() {
        Game some = new Game(30, 500, 500);
        some.perRound = 10;
        assertEquals(new Result(30, 0, null), TrapArrowVisit.run(some, 1));

        Game many = new Game(1_000, 5_000, 5_000);
        many.perRound = 1;
        assertEquals(new Result(TrapArrowVisit.MAX_ROUNDS, 1_000 - TrapArrowVisit.MAX_ROUNDS, null),
                TrapArrowVisit.run(many, 1));
        assertEquals(1, many.steps.stream().filter(step -> step.startsWith("select")).count());
    }

    @Test
    void stopsAtTheFirstSurpriseAndReportsWhatIsKnown() {
        Game game = new Game(30, 500, 500);
        game.perRound = 10;
        game.failingRound = 2;

        Result result = TrapArrowVisit.run(game, 1);

        assertEquals(10, result.given());
        assertEquals(20, result.left());
        assertTrue(result.problem().contains("surprise"));
        assertEquals(List.of("select 1", "contribute 1", "contribute 1"), game.steps);
    }

    /** Two traps with room for some arrows. */
    private static final class Game implements TrapArrowVisit.Host {

        private final List<String> steps = new ArrayList<>();
        private final int[] room;
        private int arrows;
        private int perRound = Integer.MAX_VALUE;
        private int failingRound = -1;
        private int rounds;

        private Game(int arrows, int... room) {
            this.arrows = arrows;
            this.room = room;
        }

        @Override
        public Enhancement select(int trap) {
            steps.add("select " + trap);
            return window(trap);
        }

        @Override
        public Enhancement contribute(Enhancement before) {
            steps.add("contribute " + before.trap());
            if (++rounds == failingRound) {
                throw new UnexpectedScreenException("a surprise");
            }
            int given = Math.min(perRound, Math.min(arrows, room[before.trap() - 1]));
            arrows -= given;
            room[before.trap() - 1] -= given;
            return window(before.trap());
        }

        private Enhancement window(int trap) {
            return new Enhancement(trap, room[trap - 1] == 0, 0, arrows);
        }
    }
}
