package dev.frostguard.tasks.combat.squads;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which heroes go into which formation. Formation 1 calls the rally, the others join.
 *
 * @param squads the squads to build, in the order of their formations
 * @param reserved heroes with a place in one of these squads, so they must not fill up another
 */
record BearSquadPlan(List<Squad> squads, Set<BearHero> reserved) {

    static final int RALLY_FORMATION = 1;
    static final int LAST_FORMATION = 7;

    /** @param heroes the named heroes, the first one leads. The strongest other heroes fill the open classes. */
    record Squad(int formation, List<BearHero> heroes) {

        int openPlaces() {
            return TroopClass.values().length - heroes.size();
        }

        @Override
        public String toString() {
            return formation + " " + (heroes.isEmpty() ? "strongest heroes"
                    : heroes.stream().map(BearHero::toString).collect(Collectors.joining(", ")));
        }
    }

    /**
     * @param stars the star points of every named hero the account owns, six points per star
     * @param formations the unlocked formations out of 1 to 7
     */
    static BearSquadPlan of(Map<BearHero, Integer> stars, List<Integer> formations) {
        List<Squad> squads = new ArrayList<>();
        Set<BearHero> reserved = EnumSet.noneOf(BearHero.class);
        if (formations.contains(RALLY_FORMATION)) {
            List<BearHero> callers = new ArrayList<>();
            for (List<BearHero> choices : BearHero.RALLY) {
                byStars(choices, stars, reserved).stream().findFirst().ifPresent(callers::add);
            }
            squads.add(new Squad(RALLY_FORMATION, List.copyOf(callers)));
            reserved.addAll(callers);
        }
        List<BearHero> leads = byStars(BearHero.JOIN_LEADS, stars, reserved);
        List<Integer> joining = formations.stream().filter(formation -> formation != RALLY_FORMATION).sorted().toList();
        for (int index = 0; index < Math.min(leads.size(), joining.size()); index++) {
            squads.add(new Squad(joining.get(index), List.of(leads.get(index))));
            reserved.add(leads.get(index));
        }
        return new BearSquadPlan(List.copyOf(squads), Set.copyOf(reserved));
    }

    /** Sorting is stable, so heroes with equal stars keep the order of the list. */
    private static List<BearHero> byStars(List<BearHero> choices, Map<BearHero, Integer> stars, Set<BearHero> taken) {
        return choices.stream().filter(hero -> stars.containsKey(hero) && !taken.contains(hero))
                .sorted(Comparator.comparing(stars::get, Comparator.reverseOrder())).toList();
    }
}
