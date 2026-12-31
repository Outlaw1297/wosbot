package dev.frostguard.tasks.combat.squads;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import dev.frostguard.tasks.combat.squads.BearSquadPlan.Squad;
import dev.frostguard.tasks.combat.squads.TroopPool.Mix;
import dev.frostguard.tasks.combat.squads.TroopPool.Row;

/** Builds the squads one after the other and then loads each saved formation again to check it. */
final class BearSquadVisit {

    private static final int ATTEMPTS = 2;

    /** The screen did not show what a step expected. Nothing is saved by the step that failed. */
    static final class UnexpectedScreenException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        UnexpectedScreenException(String message) {
            super(message);
        }
    }

    /** Every method can throw {@link UnexpectedScreenException}. */
    interface Host {

        /** The unlocked formations out of 1 to {@link BearSquadPlan#LAST_FORMATION}. */
        List<Integer> unlockedFormations();

        /** Opens the hero window from the Squads page or a window left open on it, and removes all heroes. */
        void openEmptyHeroWindow();

        Map<BearHero, Integer> readStars();

        void assign(BearHero hero);

        /** Assigns the strongest hero of a class the squad still lacks. Empty when nobody is left. */
        Optional<Portrait> assignStrongest(Set<BearHero> reserved, List<Portrait> used);

        /** Closes the hero window, removes all troops and returns how many the squad can hold. */
        int closeHeroWindow();

        List<Row> readTroops();

        void enterTroops(Map<Row, Integer> troops);

        void save(int formation);

        /** Loads every saved formation again and returns those that differ from what was saved. */
        List<Integer> findWrongFormations(List<Saved> saved);

        /** Keeps the frame of a failure before the saved formations are checked. */
        void keepEvidence();

        void info(String message);
    }

    record Saved(Squad squad, int troops) {
    }

    /**
     * @param saved formations that were saved and checked
     * @param problem {@code null} when every planned squad was saved and checked
     * @param unreached planned formations that the build stopped before saving
     */
    record Result(List<Saved> saved, String problem, List<Integer> unreached) {
        Result(List<Saved> saved, String problem) {
            this(saved, problem, List.of());
        }
    }

    private final Host host;
    private final Mix mix;
    private final List<Saved> saved = new ArrayList<>();
    private List<Portrait> used = List.of();
    private TroopPool pool;
    private final List<Integer> unreached = new ArrayList<>();

    private BearSquadVisit(Host host, Mix mix) {
        this.host = host;
        this.mix = mix;
    }

    static Result run(Host host, Mix mix) {
        BearSquadVisit visit = new BearSquadVisit(host, mix);
        try {
            String problem = visit.build();
            return new Result(List.copyOf(visit.saved), problem, List.copyOf(visit.unreached));
        } catch (UnexpectedScreenException exception) {
            return new Result(List.of(), exception.getMessage());
        }
    }

    private String build() {
        List<Integer> formations = host.unlockedFormations();
        host.openEmptyHeroWindow();
        Map<BearHero, Integer> stars = host.readStars();
        BearSquadPlan plan = BearSquadPlan.of(stars, formations);
        host.info("Star points (6 per star): " + stars + ". Open formations: " + formations + ". Squads: "
                + plan.squads());
        if (plan.squads().isEmpty()) {
            return "no formation is open";
        }
        String stopped = null;
        for (int index = 0; index < plan.squads().size(); index++) {
            Squad squad = plan.squads().get(index);
            boolean callsRally = squad.formation() == BearSquadPlan.RALLY_FORMATION;
            try {
                build(squad, plan.reserved(), callsRally ? 1 : plan.squads().size() - index);
            } catch (UnexpectedScreenException exception) {
                stopped = exception.getMessage();
                plan.squads().subList(index, plan.squads().size())
                        .forEach(left -> unreached.add(left.formation()));
                break;
            }
        }
        if (saved.isEmpty()) {
            return stopped;
        }
        // What was saved before a failure is still worth using, once it has passed the same check.
        if (stopped != null) {
            host.keepEvidence();
        }
        List<Integer> wrong;
        try {
            wrong = host.findWrongFormations(List.copyOf(saved));
        } catch (UnexpectedScreenException exception) {
            saved.clear();
            String unchecked = "the saved formations could not be checked: " + exception.getMessage();
            return stopped == null ? unchecked : stopped + "; " + unchecked;
        }
        saved.removeIf(entry -> wrong.contains(entry.squad().formation()));
        if (wrong.isEmpty()) {
            return stopped;
        }
        String differs = "formations " + wrong + " do not show what was saved";
        return stopped == null ? differs : stopped + "; " + differs;
    }

    private void build(Squad squad, Set<BearHero> reserved, int squadsLeft) {
        for (int attempt = 1; ; attempt++) {
            try {
                tryToBuild(squad, reserved, squadsLeft);
                return;
            } catch (UnexpectedScreenException exception) {
                if (attempt == ATTEMPTS) {
                    throw new UnexpectedScreenException("formation " + squad.formation() + ": "
                            + exception.getMessage());
                }
                host.info("Formation " + squad.formation() + " starts over: " + exception.getMessage());
            }
        }
    }

    private void tryToBuild(Squad squad, Set<BearHero> reserved, int squadsLeft) {
        host.openEmptyHeroWindow();
        squad.heroes().forEach(host::assign);
        List<Portrait> usedNow = new ArrayList<>(used);
        for (int place = 0; place < squad.openPlaces(); place++) {
            Optional<Portrait> hero = host.assignStrongest(reserved, usedNow);
            if (hero.isEmpty()) {
                break;
            }
            usedNow.add(hero.get());
        }
        int capacity = host.closeHeroWindow();
        if (pool == null) {
            pool = new TroopPool(host.readTroops());
        }
        TroopPool poolNow = new TroopPool(pool);
        Map<Row, Integer> troops = poolNow.take(capacity, squadsLeft, mix);
        int total = troops.values().stream().mapToInt(Integer::intValue).sum();
        if (total == 0) {
            host.info("Formation " + squad.formation() + " is left as it is: no troops are left for it");
            return;
        }
        host.enterTroops(troops);
        host.save(squad.formation());
        pool = poolNow;
        used = usedNow;
        saved.add(new Saved(squad, total));
        host.info("Formation " + squad + " saved with " + total + " of " + capacity + " troops: " + troops);
    }
}
