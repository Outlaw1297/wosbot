package dev.frostguard.tasks.combat.squads;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.RallyFlagCoordinates;
import dev.frostguard.engine.schedule.BearTrapParticipationSchedule;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.combat.squads.BearSquadVisit.Result;
import dev.frostguard.tasks.combat.squads.BearSquadVisit.Saved;
import dev.frostguard.tasks.combat.squads.BearSquadVisit.UnexpectedScreenException;
import dev.frostguard.tasks.combat.squads.SquadScreen.HeroCard;
import dev.frostguard.tasks.combat.squads.SquadScreen.Page;
import dev.frostguard.tasks.combat.squads.SquadScreen.Size;
import dev.frostguard.tasks.combat.squads.SquadScreen.VisibleRow;
import dev.frostguard.tasks.combat.squads.TroopPool.Mix;
import dev.frostguard.tasks.combat.squads.TroopPool.Row;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/** Saves the Bear Trap squads as formations 1 to 7 in the game, see docs/task/bear-squads.md. */
public class BearSquadRoutine extends DelayedTask {

    /** Building seven squads takes several minutes and must not run into the trap. */
    static final int TRAP_DISTANCE_MINUTES = 30;
    private static final int TRAP_MINUTES = 30;
    static final int FIRST_RETRY_MINUTES = 30;
    static final int NEXT_RETRY_MINUTES = 360;

    private boolean lastVisitFailed;
    private String evidence;

    public BearSquadRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    /** Another task in between would leave the Squads page. */
    @Override
    protected boolean acceptsInjections() {
        return false;
    }

    @Override
    protected void execute() {
        LocalDateTime now = LocalDateTime.now();
        Optional<LocalDateTime> afterTrap = Boolean.TRUE.equals(
                profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, Boolean.class))
                ? BearTrapParticipationSchedule.resolve(profile).flatMap(trap -> afterTrap(trap.nextRun(), now,
                        trap.preparationMinutes() + trap.priorityLeadMinutes()))
                : Optional.empty();
        if (afterTrap.isPresent()) {
            logInfo("Bear Trap squads wait until the trap is over, " + afterTrap.get().format(DATETIME_FORMATTER) + ".");
            reschedule(afterTrap.get());
            return;
        }
        ScreenHost screen = new ScreenHost();
        evidence = null;
        Result result;
        try {
            screen.openSquads();
            result = BearSquadVisit.run(screen, new Mix(setting(ConfigurationKeyEnum.BEAR_SQUADS_INFANTRY_INT, 0),
                    setting(ConfigurationKeyEnum.BEAR_SQUADS_LANCERS_INT, 0)));
        } catch (UnexpectedScreenException exception) {
            result = new Result(List.of(), exception.getMessage());
        }
        finish(result);
        screen.leave();
    }

    /** Empty when no trap is near. */
    static Optional<LocalDateTime> afterTrap(LocalDateTime trapStart, LocalDateTime now, int preparationMinutes) {
        return trapStart.isAfter(now.plusMinutes(TRAP_DISTANCE_MINUTES)) ? Optional.empty()
                : Optional.of(trapStart.plusMinutes(preparationMinutes + TRAP_MINUTES));
    }

    void finish(Result result) {
        List<Integer> formations = result.saved().stream().map(entry -> entry.squad().formation()).toList();
        if (result.problem() != null) {
            LocalDateTime next = LocalDateTime.now().plusMinutes(
                    lastVisitFailed ? NEXT_RETRY_MINUTES : FIRST_RETRY_MINUTES);
            lastVisitFailed = true;
            logWarning("Bear Trap squads are not finished: " + result.problem() + ". Saved and checked so far: "
                    + "formations " + formations + ". Next try at " + next.format(DATETIME_FORMATTER) + "; "
                    + (evidence != null ? evidence : snapshot()) + ".");
            useCheckedPartInBearTrap(formations, result.unreached());
            reschedule(next);
            return;
        }
        lastVisitFailed = false;
        logInfo("Bear Trap squads saved and checked in formations " + formations + ".");
        useInBearTrap(formations);
        if (Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.BEAR_SQUADS_REPEAT_BOOL, Boolean.class))) {
            LocalDateTime next = LocalDateTime.now().plusDays(setting(
                    ConfigurationKeyEnum.BEAR_SQUADS_REBUILD_DAYS_INT, 1));
            logInfo("Next build of the Bear Trap squads at " + next.format(DATETIME_FORMATTER) + ".");
            reschedule(next);
            return;
        }
        logInfo("The Bear Trap squads were to be built once, so the task turns itself off.");
        setRecurring(false);
        store(ConfigurationKeyEnum.BEAR_SQUADS_ENABLED_BOOL, false);
    }

    /** The Bear Trap must not send formations that this build left alone. */
    private void useInBearTrap(List<Integer> formations) {
        if (formations.contains(BearSquadPlan.RALLY_FORMATION)) {
            store(ConfigurationKeyEnum.BEAR_TRAP_RALLY_FLAG_INT, BearSquadPlan.RALLY_FORMATION);
        }
        String joining = formations.stream().filter(formation -> formation != BearSquadPlan.RALLY_FORMATION)
                .map(String::valueOf).collect(Collectors.joining(","));
        if (joining.isEmpty()) {
            logWarning("No joining squad could be built, so the Join Flag setting stays as it is.");
            return;
        }
        store(ConfigurationKeyEnum.BEAR_TRAP_JOIN_FLAG_INT, joining);
        logInfo("Bear Trap now joins with formations " + joining + ".");
    }

    /**
     * Uses what an unfinished build checked. Formations already in use that this build did not reach
     * stay, so that a rebuild failing early does not shrink the list of an earlier one.
     */
    private void useCheckedPartInBearTrap(List<Integer> checked, List<Integer> unreached) {
        if (checked.contains(BearSquadPlan.RALLY_FORMATION)) {
            store(ConfigurationKeyEnum.BEAR_TRAP_RALLY_FLAG_INT, BearSquadPlan.RALLY_FORMATION);
        }
        List<Integer> joining = new ArrayList<>(checked);
        joining.remove(Integer.valueOf(BearSquadPlan.RALLY_FORMATION));
        if (joining.isEmpty()) {
            return;
        }
        String current = profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_JOIN_FLAG_INT, String.class);
        for (String part : (current == null ? "" : current).split(",")) {
            for (int formation : unreached) {
                if (formation != BearSquadPlan.RALLY_FORMATION && part.trim().equals(String.valueOf(formation))) {
                    joining.add(formation);
                }
            }
        }
        String flags = joining.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
        store(ConfigurationKeyEnum.BEAR_TRAP_JOIN_FLAG_INT, flags);
        logInfo("Bear Trap joins with formations " + flags + " until the build is finished.");
    }

    private void store(ConfigurationKeyEnum key, Object value) {
        if (!write(key, value)) {
            logWarning("The setting " + key.name() + " could not be changed to " + value + ".");
        }
    }

    boolean write(ConfigurationKeyEnum key, Object value) {
        return writeProfileSetting(key, value);
    }

    String snapshot() {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "bearsquads", "not-finished", profile);
    }

    private int setting(ConfigurationKeyEnum key, int minimum) {
        Integer value = profile.getConfig(key, Integer.class);
        return Math.max(minimum, value == null ? Integer.parseInt(key.getDefaultValue()) : value);
    }

    private String readText(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text;
        } catch (OcrException exception) {
            logDebug("Squad text could not be read: " + exception.getMessage());
            return "";
        }
    }

    private final class ScreenHost implements BearSquadVisit.Host {

        private static final AreaData TROOPS_BUTTON = AreaData.of(225, 1225, 315, 1255);
        private static final AreaData SQUADS_BUTTON = AreaData.of(300, 1190, 420, 1222);
        private static final AreaData BACK_ARROW = AreaData.of(28, 28, 52, 52);
        private static final AreaData FIRST_HERO = AreaData.of(130, 380, 190, 430);
        private static final AreaData ASSIGN_OR_REMOVE = AreaData.of(450, 988, 580, 1018);
        private static final AreaData CLOSE_HEROES = AreaData.of(632, 144, 648, 160);
        private static final AreaData WITHDRAW_ALL = AreaData.of(50, 1175, 85, 1205);
        private static final AreaData SAVE = AreaData.of(480, 1200, 620, 1235);
        private static final AreaData NUMBER_OK = AreaData.of(625, 1208, 655, 1226);
        private static final List<AreaData> HERO_PLACES = List.of(AreaData.of(142, 330, 202, 390),
                AreaData.of(330, 330, 390, 390), AreaData.of(518, 330, 578, 390));

        private static final PointData HEROES_LOW = new PointData(360, 830);
        private static final PointData HEROES_HIGH = new PointData(360, 720);
        /** Left of the sliders, which would move with the finger. */
        private static final PointData TROOPS_LOW = new PointData(70, 940);
        private static final PointData TROOPS_HIGH = new PointData(70, 840);
        /** Slow, because the lists slide on: a swipe of one second moved the troop list up to twice as far as this. */
        private static final int SCROLL_MS = 2_000;
        private static final int FLING_MS = 200;
        private static final int MAX_FLINGS = 10;
        private static final int MAX_PAGES = 40;

        private static final int WAIT_CHECKS = 10;
        private static final long WAIT_MS = 400;
        private static final long PAGE_SETTLE_MS = 1_000;
        private static final int TRIES = 3;

        /** The heroes on the Squads page when each formation was saved. */
        private final Map<Integer, SquadScreen> savedScreens = new LinkedHashMap<>();

        private SquadScreen screen() {
            return new SquadScreen(emuManager.captureScreen(EMULATOR_NUMBER), BearSquadRoutine.this::readText);
        }

        private SquadScreen waitFor(String expected, Predicate<SquadScreen> condition) {
            for (int check = 1; check <= WAIT_CHECKS; check++) {
                sleepTask(WAIT_MS);
                SquadScreen screen = screen();
                if (condition.test(screen)) {
                    return screen;
                }
            }
            throw new UnexpectedScreenException(expected);
        }

        private SquadScreen waitFor(Page page) {
            waitFor("the page " + page + " did not open", screen -> screen.page() == page);
            // Windows fade in, and the troop list fills a moment after its page.
            sleepTask(PAGE_SETTLE_MS);
            return screen();
        }

        void openSquads() {
            tapInside(CommonGameAreas.PROFILE_AVATAR);
            waitFor(Page.PROFILE);
            tapInside(TROOPS_BUTTON);
            waitFor(Page.TROOPS);
            tapInside(SQUADS_BUTTON);
            waitFor(Page.SQUADS);
        }

        /** Any other page is left to the navigation of the next task. */
        void leave() {
            SquadScreen screen = screen();
            for (int steps = 0; steps < 5 && screen.page() != Page.OTHER; steps++) {
                goBack(screen);
                screen = screen();
            }
        }

        private void goBack(SquadScreen screen) {
            if (screen.isNumberBoxOpen()) {
                tapInside(NUMBER_OK);
            } else {
                switch (screen.page()) {
                    case SAVE -> pressBack();
                    case HEROES -> tapInside(CLOSE_HEROES);
                    default -> tapInside(BACK_ARROW);
                }
            }
            sleepTask(PAGE_SETTLE_MS);
        }

        private void returnToSquads() {
            SquadScreen screen = screen();
            for (int steps = 0; steps < TRIES && (screen.page() == Page.SAVE || screen.page() == Page.HEROES
                    || screen.isNumberBoxOpen()); steps++) {
                goBack(screen);
                screen = screen();
            }
            waitFor(Page.SQUADS);
        }

        @Override
        public List<Integer> unlockedFormations() {
            return marchHelper.unlockedFormations(BearSquadPlan.LAST_FORMATION);
        }

        @Override
        public void openEmptyHeroWindow() {
            returnToSquads();
            tapInside(FIRST_HERO);
            waitFor(Page.HEROES);
            // Removing the first hero moves the others up, so the last one goes first.
            for (int place = HERO_PLACES.size() - 1; place >= 0; place--) {
                int current = place;
                if (screen().hasHero(place)) {
                    tapInside(HERO_PLACES.get(place));
                    waitFor("hero " + (place + 1) + " could not be chosen for removal", SquadScreen::canRemove);
                    tapInside(ASSIGN_OR_REMOVE);
                    waitFor("hero " + (place + 1) + " was not removed", screen -> !screen.hasHero(current));
                }
            }
            tapInside(HERO_PLACES.get(0));
            sleepTask(PAGE_SETTLE_MS);
        }

        @Override
        public Map<BearHero, Integer> readStars() {
            Map<BearHero, Integer> stars = new EnumMap<>(BearHero.class);
            searchHeroes(screen -> {
                for (BearHero hero : BearHero.values()) {
                    if (!stars.containsKey(hero)) {
                        screen.heroCard(hero).ifPresent(card -> stars.put(hero, card.stars()));
                    }
                }
                return Optional.empty();
            });
            return stars;
        }

        /** Shows the hero list from top to bottom until the search finds a card. */
        private Optional<HeroCard> searchHeroes(Function<SquadScreen, Optional<HeroCard>> search) {
            rewind(HEROES_HIGH, HEROES_LOW, SquadScreen::hasSameCards);
            ListPages<SquadScreen> list = pages(HEROES_LOW, HEROES_HIGH, SquadScreen::hasSameCards,
                    (before, after) -> overlaps(before.heroCards(), after.heroCards()));
            SquadScreen page = screen();
            for (int pages = 1; pages <= MAX_PAGES; pages++) {
                Optional<HeroCard> found = search.apply(page);
                if (found.isPresent()) {
                    return found;
                }
                Optional<SquadScreen> next = list.after(page);
                if (next.isEmpty()) {
                    return Optional.empty();
                }
                page = next.get();
            }
            throw new UnexpectedScreenException("the hero list has no end");
        }

        private static boolean overlaps(List<HeroCard> before, List<HeroCard> after) {
            return after.stream().anyMatch(card -> before.stream()
                    .anyMatch(other -> other.portrait().isSameHero(card.portrait())));
        }

        private ListPages<SquadScreen> pages(PointData low, PointData high,
                BiPredicate<SquadScreen, SquadScreen> unchanged, BiPredicate<SquadScreen, SquadScreen> overlap) {
            PointData third = new PointData(high.getX(), high.getY() + (low.getY() - high.getY()) / 3);
            return new ListPages<>(() -> scroll(low, high), () -> scroll(high, third), unchanged, overlap);
        }

        private SquadScreen scroll(PointData from, PointData to) {
            swipe(from, to, SCROLL_MS);
            sleepTask(700);
            return screen();
        }

        private void rewind(PointData from, PointData to, BiPredicate<SquadScreen, SquadScreen> notMoved) {
            SquadScreen before = screen();
            for (int flings = 1; flings <= MAX_FLINGS; flings++) {
                swipe(from, to, FLING_MS);
                sleepTask(900);
                SquadScreen after = screen();
                if (notMoved.test(after, before)) {
                    return;
                }
                before = after;
            }
            throw new UnexpectedScreenException("a list did not return to its top");
        }

        @Override
        public void assign(BearHero hero) {
            HeroCard card = searchHeroes(screen -> screen.heroCard(hero))
                    .orElseThrow(() -> new UnexpectedScreenException(hero + " is no longer in the hero list"));
            assign(card, hero.toString());
        }

        @Override
        public Optional<Portrait> assignStrongest(Set<BearHero> reserved, List<Portrait> used) {
            Optional<HeroCard> strongest = searchHeroes(screen -> {
                List<Portrait> taken = new ArrayList<>(used);
                reserved.forEach(hero -> screen.heroCard(hero).ifPresent(card -> taken.add(card.portrait())));
                return screen.heroCards().stream()
                        .filter(card -> taken.stream().noneMatch(card.portrait()::isSameHero)).findFirst();
            });
            strongest.ifPresent(card -> assign(card, "the strongest free hero"));
            return strongest.map(HeroCard::portrait);
        }

        /** The list offers only classes that the squad lacks, and the game itself moves on to the next empty place. */
        private void assign(HeroCard card, String name) {
            SquadScreen before = screen();
            int place = 0;
            while (place < HERO_PLACES.size() && before.hasHero(place)) {
                place++;
            }
            if (place == HERO_PLACES.size()) {
                throw new UnexpectedScreenException("no place is free for " + name);
            }
            int free = place;
            // The game chooses the first card by itself.
            if (!before.isChosen(card)) {
                tapNear(new PointData((card.box().topLeft().getX() + card.box().bottomRight().getX()) / 2,
                        (card.box().topLeft().getY() + card.box().bottomRight().getY()) / 2));
            }
            waitFor(name + " could not be chosen", screen -> screen.isChosen(card) && screen.canAssign());
            tapInside(ASSIGN_OR_REMOVE);
            waitFor(name + " was not assigned", screen -> screen.hasHero(free));
            sleepTask(PAGE_SETTLE_MS);
        }

        @Override
        public int closeHeroWindow() {
            tapInside(CLOSE_HEROES);
            waitFor(Page.SQUADS);
            // Adding heroes fills the squad with troops. With none in it, the same button would add some.
            for (int tries = 0; tries < TRIES; tries++) {
                Size size = readSize();
                if (size.selected() == 0) {
                    return size.capacity();
                }
                tapInside(WITHDRAW_ALL);
                sleepTask(PAGE_SETTLE_MS);
            }
            throw new UnexpectedScreenException("the troops could not be withdrawn");
        }

        private Size readSize() {
            return waitFor("the squad size could not be read", screen -> screen.size().isPresent()).size().orElseThrow();
        }

        @Override
        public List<Row> readTroops() {
            List<Row> rows = new ArrayList<>();
            searchTroops(page -> {
                page.forEach(entry -> {
                    if (!rows.contains(entry.row())) {
                        rows.add(entry.row());
                    }
                });
                return false;
            });
            return rows;
        }

        @Override
        public void enterTroops(Map<Row, Integer> troops) {
            Map<Row, Integer> missing = new LinkedHashMap<>(troops);
            searchTroops(page -> {
                for (VisibleRow visible : page) {
                    Integer amount = missing.remove(visible.row());
                    if (amount != null) {
                        enter(visible.countField(), amount);
                    }
                }
                return missing.isEmpty();
            });
            int total = troops.values().stream().mapToInt(Integer::intValue).sum();
            int selected = readSize().selected();
            if (selected != total) {
                throw new UnexpectedScreenException(selected + " troops were taken over instead of " + total);
            }
        }

        private void enter(AreaData countField, int amount) {
            tapInside(countField);
            waitFor("the box for a troop count did not open", SquadScreen::isNumberBoxOpen);
            // The box starts with the 0 that is already there.
            emuManager.writeText(EMULATOR_NUMBER, String.valueOf(amount));
            sleepTask(WAIT_MS);
            tapInside(NUMBER_OK);
            waitFor("the box for a troop count did not close", screen -> !screen.isNumberBoxOpen());
        }

        /** Shows the troop list from top to bottom until the visitor is done or the list ends. */
        private void searchTroops(Predicate<List<VisibleRow>> visitor) {
            rewind(TROOPS_HIGH, TROOPS_LOW, SquadScreen::hasSameTroopList);
            ListPages<SquadScreen> list = pages(TROOPS_LOW, TROOPS_HIGH, SquadScreen::hasSameTroopList,
                    ScreenHost::overlaps);
            List<VisibleRow> rows = screen().troopRows();
            for (int pages = 1; pages <= MAX_PAGES; pages++) {
                if (rows.isEmpty()) {
                    throw new UnexpectedScreenException("the troop list could not be read");
                }
                if (visitor.test(rows)) {
                    return;
                }
                // The visitor may have changed the numbers in the list, so the page is taken again.
                Optional<SquadScreen> next = list.after(screen());
                if (next.isEmpty()) {
                    return;
                }
                rows = next.get().troopRows();
            }
            throw new UnexpectedScreenException("the troop list has no end");
        }

        private static boolean overlaps(SquadScreen before, SquadScreen after) {
            List<Row> known = before.troopRows().stream().map(VisibleRow::row).toList();
            return after.troopRows().stream().map(VisibleRow::row).anyMatch(known::contains);
        }

        @Override
        public void save(int formation) {
            SquadScreen squad = screen();
            if (!squad.canSave()) {
                throw new UnexpectedScreenException("the Save button is not active");
            }
            tapInside(SAVE);
            tapInside(waitFor(Page.SAVE).formationTile(formation)
                    .orElseThrow(() -> new UnexpectedScreenException("the save window closed")));
            SquadScreen window = waitFor("formation " + formation + " could not be chosen for saving",
                    screen -> screen.isFormationChosen(formation) && screen.confirmButton().isPresent());
            if (window.quantityBoxToTick().isPresent()) {
                tapInside(window.quantityBoxToTick().get());
                window = waitFor("the window saves a troop ratio instead of troop numbers",
                        screen -> screen.confirmButton().isPresent() && screen.quantityBoxToTick().isEmpty());
            }
            tapInside(window.confirmButton().orElseThrow());
            waitFor(Page.SQUADS);
            savedScreens.put(formation, squad);
        }

        @Override
        public void keepEvidence() {
            evidence = snapshot();
        }

        @Override
        public List<Integer> findWrongFormations(List<Saved> saved) {
            SquadScreen shown = screen();
            if (shown.page() != Page.SQUADS || shown.isNumberBoxOpen()) {
                returnToSquads();
            }
            // Opening the page again makes sure that the game loads what it stored.
            tapInside(BACK_ARROW);
            waitFor(Page.TROOPS);
            tapInside(SQUADS_BUTTON);
            waitFor(Page.SQUADS);
            List<Integer> wrong = new ArrayList<>();
            for (Saved entry : saved) {
                int formation = entry.squad().formation();
                tapNear(RallyFlagCoordinates.pointForFlag(formation));
                try {
                    waitFor("", screen -> screen.size().map(Size::selected).orElse(-1) == entry.troops()
                            && screen.hasSameHeroes(savedScreens.get(formation)));
                } catch (UnexpectedScreenException exception) {
                    wrong.add(formation);
                }
            }
            return wrong;
        }

        @Override
        public void info(String message) {
            logInfo("Bear Trap squads: " + message + ".");
        }
    }
}
