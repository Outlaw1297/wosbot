package dev.frostguard.tasks.combat.squads;

import static dev.frostguard.tasks.combat.squads.BearHero.BLANCHETTE;
import static dev.frostguard.tasks.combat.squads.BearHero.BRADLEY;
import static dev.frostguard.tasks.combat.squads.BearHero.HECTOR;
import static dev.frostguard.tasks.combat.squads.BearHero.JASSER;
import static dev.frostguard.tasks.combat.squads.BearHero.JERONIMO;
import static dev.frostguard.tasks.combat.squads.BearHero.JESSIE;
import static dev.frostguard.tasks.combat.squads.BearHero.MAGNUS;
import static dev.frostguard.tasks.combat.squads.BearHero.MIA;
import static dev.frostguard.tasks.combat.squads.BearHero.REINA;
import static dev.frostguard.tasks.combat.squads.BearHero.RUFUS;
import static dev.frostguard.tasks.combat.squads.BearHero.SEO_YOON;
import static dev.frostguard.tasks.combat.squads.BearHero.SONYA;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.combat.squads.BearSquadPlan.Squad;

class BearSquadPlanTest {

    private static final List<Integer> ALL = List.of(1, 2, 3, 4, 5, 6, 7);

    @Test
    void joiningSquadsAreLedByTheHeroesWithTheMostStars() {
        BearSquadPlan plan = BearSquadPlan.of(Map.ofEntries(Map.entry(HECTOR, 26), Map.entry(MIA, 25),
                Map.entry(RUFUS, 24), Map.entry(BLANCHETTE, 19), Map.entry(JESSIE, 30), Map.entry(JASSER, 30),
                Map.entry(SEO_YOON, 29), Map.entry(MAGNUS, 23), Map.entry(REINA, 24), Map.entry(BRADLEY, 30),
                Map.entry(SONYA, 18)), ALL);

        assertEquals(List.of(new Squad(1, List.of(HECTOR, MIA, RUFUS)), new Squad(2, List.of(JESSIE)),
                new Squad(3, List.of(JASSER)), new Squad(4, List.of(BRADLEY)), new Squad(5, List.of(SEO_YOON)),
                new Squad(6, List.of(REINA)), new Squad(7, List.of(MAGNUS))), plan.squads());
        assertEquals(Set.of(HECTOR, MIA, RUFUS, JESSIE, JASSER, BRADLEY, SEO_YOON, REINA, MAGNUS), plan.reserved());
    }

    @Test
    void theHeroWithMoreStarsCallsTheRallyAndTheOtherOneCanLeadAJoin() {
        BearSquadPlan plan = BearSquadPlan.of(Map.of(HECTOR, 12, JERONIMO, 18, MIA, 6, RUFUS, 6, BLANCHETTE, 12),
                ALL);

        assertEquals(List.of(new Squad(1, List.of(JERONIMO, MIA, BLANCHETTE))), plan.squads());
    }

    @Test
    void equalStarsKeepJeronimoAndBlanchetteFreeForJoining() {
        BearSquadPlan plan = BearSquadPlan.of(Map.of(HECTOR, 12, JERONIMO, 12, MIA, 6, RUFUS, 6, BLANCHETTE, 6),
                ALL);

        assertEquals(List.of(new Squad(1, List.of(HECTOR, MIA, RUFUS)), new Squad(2, List.of(JERONIMO)),
                new Squad(3, List.of(BLANCHETTE))), plan.squads());
    }

    @Test
    void anAccountWithoutTheRallyHeroesStillGetsARallySquad() {
        BearSquadPlan plan = BearSquadPlan.of(Map.of(JESSIE, 6, JASSER, 11), List.of(1, 2, 3));

        assertEquals(List.of(new Squad(1, List.of()), new Squad(2, List.of(JASSER)), new Squad(3, List.of(JESSIE))),
                plan.squads());
        assertEquals(3, plan.squads().get(0).openPlaces());
    }

    @Test
    void lockedFormationsAreLeftOut() {
        BearSquadPlan plan = BearSquadPlan.of(Map.of(JESSIE, 6, JASSER, 11, BRADLEY, 5), List.of(1, 2));

        assertEquals(List.of(1, 2), plan.squads().stream().map(Squad::formation).toList());
        assertEquals(Set.of(JASSER), plan.reserved());
    }
}
