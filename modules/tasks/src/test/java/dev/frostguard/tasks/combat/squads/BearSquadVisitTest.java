package dev.frostguard.tasks.combat.squads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.combat.squads.BearSquadVisit.Result;
import dev.frostguard.tasks.combat.squads.BearSquadVisit.Saved;
import dev.frostguard.tasks.combat.squads.BearSquadVisit.UnexpectedScreenException;
import dev.frostguard.tasks.combat.squads.TroopPool.Mix;
import dev.frostguard.tasks.combat.squads.TroopPool.Row;

class BearSquadVisitTest {

    private static final Row MARKSMEN = new Row("Helios Marksman", TroopClass.MARKSMAN, 300);
    private static final Row INFANTRY = new Row("Apex Infantry", TroopClass.INFANTRY, 300);
    private static final Row LANCERS = new Row("Apex Lancer", TroopClass.LANCER, 300);

    private final Game game = new Game();

    @Test
    void savesEveryFormationWithEachHeroOnlyOnce() {
        Result result = run();

        assertNull(result.problem());
        assertEquals(List.of(1, 2, 3), formations(result));
        assertEquals(List.of("Hector", "Mia", "Rufus"), game.saved.get(1).heroes());
        assertEquals(List.of("Jasser", "extra 1", "extra 2"), game.saved.get(2).heroes());
        assertEquals(List.of("Jessie", "extra 3", "extra 4"), game.saved.get(3).heroes());
        assertEquals(Map.of(INFANTRY, 1, LANCERS, 10, MARKSMEN, 89), game.saved.get(1).troops());
    }

    @Test
    void aFailedSquadStartsOverAndTakesTheSameTroops() {
        game.failingEntries = 1;

        Result result = run();

        assertNull(result.problem());
        assertEquals(List.of(1, 2, 3), formations(result));
        assertEquals(Map.of(INFANTRY, 1, LANCERS, 10, MARKSMEN, 89), game.saved.get(1).troops());
    }

    @Test
    void stopsWithoutSavingWhenASquadFailsTwice() {
        game.failingEntries = 2;

        Result result = run();

        assertEquals(List.of(), formations(result));
        assertTrue(game.saved.isEmpty());
        assertTrue(result.problem().startsWith("formation 1: "), result.problem());
    }

    @Test
    void checksTheFormationsSavedBeforeALaterOneFailed() {
        game.failingHero = "Jessie";
        game.wrong = List.of(1);

        Result result = run();

        assertEquals(List.of(2), formations(result));
        assertEquals(List.of(3), result.unreached());
        assertTrue(result.problem().startsWith("formation 3: "), result.problem());
        assertEquals(List.of("evidence", "check"), game.steps);
    }

    @Test
    void handsOverNothingThatCouldNotBeChecked() {
        game.failingHero = "Jessie";
        game.checkFails = true;

        Result result = run();

        assertEquals(List.of(), formations(result));
        assertTrue(result.problem().contains("could not be checked"), result.problem());
    }

    @Test
    void reportsAFormationThatDoesNotShowWhatWasSaved() {
        game.wrong = List.of(2);

        Result result = run();

        assertEquals(List.of(1, 3), formations(result));
        assertEquals("formations [2] do not show what was saved", result.problem());
    }

    @Test
    void leavesFormationsAloneOnceTheTroopsRunOut() {
        game.rows = List.of(new Row("Rookie Marksman", TroopClass.MARKSMAN, 100));

        Result result = run();

        assertNull(result.problem());
        assertEquals(List.of(1), formations(result));
        assertEquals(Set.of(1), game.saved.keySet());
    }

    @Test
    void savesNothingWhenNoFormationIsReadable() {
        game.formations = List.of();

        assertEquals("no formation is open", run().problem());
        assertTrue(game.saved.isEmpty());
    }

    private Result run() {
        return BearSquadVisit.run(game, new Mix(1, 10));
    }

    private static List<Integer> formations(Result result) {
        return result.saved().stream().map(entry -> entry.squad().formation()).toList();
    }

    /** Offers an unlimited number of unnamed heroes and holds 100 troops per squad. */
    private static final class Game implements BearSquadVisit.Host {
        private record Formation(List<String> heroes, Map<Row, Integer> troops) {
        }

        private final Map<Integer, Formation> saved = new TreeMap<>();
        private List<Integer> formations = List.of(1, 2, 3);
        private List<Row> rows = List.of(MARKSMEN, INFANTRY, LANCERS);
        private List<Integer> wrong = List.of();
        private int failingEntries;
        private String failingHero;
        private boolean checkFails;
        private final List<String> steps = new ArrayList<>();
        private List<String> heroes = new ArrayList<>();
        private Map<Row, Integer> troops = Map.of();

        @Override
        public List<Integer> unlockedFormations() {
            return formations;
        }

        @Override
        public void openEmptyHeroWindow() {
            heroes = new ArrayList<>();
            troops = Map.of();
        }

        @Override
        public Map<BearHero, Integer> readStars() {
            return Map.of(BearHero.HECTOR, 26, BearHero.MIA, 25, BearHero.RUFUS, 24, BearHero.JESSIE, 18,
                    BearHero.JASSER, 30);
        }

        @Override
        public void assign(BearHero hero) {
            if (hero.toString().equals(failingHero)) {
                throw new UnexpectedScreenException("the hero is missing");
            }
            heroes.add(hero.toString());
        }

        @Override
        public Optional<Portrait> assignStrongest(Set<BearHero> reserved, List<Portrait> used) {
            Portrait next = new Portrait(new int[] {used.size() + 1});
            heroes.add("extra " + next.pixels()[0]);
            return Optional.of(next);
        }

        @Override
        public int closeHeroWindow() {
            return 100;
        }

        @Override
        public List<Row> readTroops() {
            return rows;
        }

        @Override
        public void enterTroops(Map<Row, Integer> entered) {
            if (failingEntries-- > 0) {
                throw new UnexpectedScreenException("the troops do not add up");
            }
            troops = new LinkedHashMap<>(entered);
        }

        @Override
        public void save(int formation) {
            saved.put(formation, new Formation(List.copyOf(heroes), troops));
        }

        @Override
        public List<Integer> findWrongFormations(List<Saved> entries) {
            steps.add("check");
            if (checkFails) {
                throw new UnexpectedScreenException("the page did not open");
            }
            return wrong;
        }

        @Override
        public void keepEvidence() {
            steps.add("evidence");
        }

        @Override
        public void info(String message) {
            // The outcome is asserted on the saved formations.
        }
    }
}
