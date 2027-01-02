package dev.frostguard.tasks.combat.arrows;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.NavigationHelper.AllianceMenu;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.combat.arrows.TrapArrowScreen.Enhancement;
import dev.frostguard.tasks.combat.arrows.TrapArrowVisit.Result;
import dev.frostguard.tasks.combat.arrows.TrapArrowVisit.UnexpectedScreenException;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/** Donates Explosive Arrowheads to the alliance's traps, see docs/task/bear-trap-arrows.md. */
public class TrapArrowRoutine extends DelayedTask {

    /** A trap is empty again after each bear, and arrows arrive all day. */
    static final int CHECK_HOURS = 6;
    static final int FIRST_RETRY_MINUTES = 30;

    private boolean lastVisitFailed;

    public TrapArrowRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.ANY;
    }

    /** Another task in between would leave the window. */
    @Override
    protected boolean acceptsInjections() {
        return false;
    }

    @Override
    protected void execute() {
        ScreenHost screen = new ScreenHost();
        Result result;
        try {
            screen.openEnhancement();
            result = TrapArrowVisit.run(screen, firstTrap());
        } catch (UnexpectedScreenException exception) {
            result = new Result(0, -1, exception.getMessage());
        }
        finish(result);
        screen.leave();
    }

    /** The trap this account fights at comes first. */
    int firstTrap() {
        Integer trap = profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_NUMBER_INT, Integer.class);
        return trap != null && trap == 2 ? 2 : 1;
    }

    void finish(Result result) {
        boolean failed = result.problem() != null;
        LocalDateTime next = failed && !lastVisitFailed ? LocalDateTime.now().plusMinutes(FIRST_RETRY_MINUTES)
                : LocalDateTime.now().plusHours(CHECK_HOURS);
        lastVisitFailed = failed;
        String outcome = "gave " + result.given() + ", " + (result.left() < 0 ? "unknown" : result.left()) + " left";
        if (failed) {
            logWarning("Bear Trap arrows: " + result.problem() + " (" + outcome + "). Next try at "
                    + next.format(DATETIME_FORMATTER) + "; " + snapshot() + ".");
        } else {
            logInfo("Bear Trap arrows: " + outcome + ". Next look at " + next.format(DATETIME_FORMATTER) + ".");
        }
        reschedule(next);
    }

    String snapshot() {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "beartraparrows", "not-finished", profile);
    }

    private String readText(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text;
        } catch (OcrException exception) {
            logDebug("Trap text could not be read: " + exception.getMessage());
            return "";
        }
    }

    private final class ScreenHost implements TrapArrowVisit.Host {

        private static final AreaData SPECIAL_BUILDINGS = AreaData.of(460, 110, 560, 130);
        /** Go puts the trap in the middle of the map, below the marching list. */
        private static final AreaData TRAP = AreaData.of(350, 490, 385, 520);
        private static final AreaData[] TABS = {AreaData.of(130, 390, 270, 420), AreaData.of(450, 390, 590, 420)};
        private static final AreaData CONTRIBUTE = AreaData.of(240, 905, 480, 955);
        /** The window for the amount starts at one arrow, with the slider at its left end. */
        private static final PointData SLIDER_START = new PointData(164, 702);
        private static final PointData SLIDER_END = new PointData(460, 702);
        private static final int SLIDER_MS = 700;
        private static final AreaData GIVE = AreaData.of(260, 805, 460, 850);
        private static final AreaData CLOSE = AreaData.of(657, 309, 673, 325);

        private static final int WAIT_CHECKS = 10;
        private static final long WAIT_MS = 500;
        private static final long MAP_MOVE_MS = 2_500;

        private TrapArrowScreen screen() {
            return new TrapArrowScreen(emuManager.captureScreen(EMULATOR_NUMBER), TrapArrowRoutine.this::readText);
        }

        private <T> T waitFor(String problem, Function<TrapArrowScreen, Optional<T>> search) {
            for (int check = 1; check <= WAIT_CHECKS; check++) {
                sleepTask(WAIT_MS);
                Optional<T> found = search.apply(screen());
                if (found.isPresent()) {
                    return found.get();
                }
            }
            throw new UnexpectedScreenException(problem);
        }

        void openEnhancement() {
            boolean territoryOpen = false;
            for (int attempt = 1; attempt <= 2 && !territoryOpen; attempt++) {
                if (!navigationHelper.navigateToAllianceMenu(AllianceMenu.TERRITORY)) {
                    throw new UnexpectedScreenException("the Territory button was not found");
                }
                territoryOpen = screen().isTerritory();
                if (!territoryOpen) {
                    for (int check = 1; check <= WAIT_CHECKS && !territoryOpen; check++) {
                        sleepTask(WAIT_MS);
                        territoryOpen = screen().isTerritory();
                    }
                }
            }
            if (!territoryOpen) {
                throw new UnexpectedScreenException("the Territory page did not open");
            }
            tapInside(SPECIAL_BUILDINGS);
            AreaData go = waitFor("no built trap is on the Special Buildings page", TrapArrowScreen::goToTrapButton);
            tapInside(go);
            sleepTask(MAP_MOVE_MS);
            tapInside(TRAP);
            ImageSearchResultData button = waitFor("the trap has no Trap Enhancement button",
                    TrapArrowScreen::enhancementButton);
            tapInside(button);
            waitFor("the Trap Enhancement window did not open", TrapArrowScreen::enhancement);
        }

        @Override
        public Enhancement select(int trap) {
            tapInside(TABS[trap - 1]);
            return steady("trap " + trap + " could not be read",
                    screen -> screen.enhancement().filter(window -> window.trap() == trap));
        }

        @Override
        public Enhancement contribute(Enhancement before) {
            tapInside(CONTRIBUTE);
            waitFor("the window for the amount did not open", screen -> positive(screen.amount()));
            swipe(SLIDER_START, SLIDER_END, SLIDER_MS);
            int amount = steady("the amount could not be read", screen -> screen.isAllSelected()
                    ? Optional.of(before.arrows()) : positive(screen.amount()));
            if (amount > before.arrows()) {
                throw new UnexpectedScreenException("the amount " + amount + " is more than the arrows " + before.arrows());
            }
            tapInside(GIVE);
            return steady("the arrows of trap " + before.trap() + " did not go down after giving " + amount,
                    screen -> screen.enhancement().filter(window -> window.trap() == before.trap()
                            && window.arrows() < before.arrows()));
        }

        /** Two equal readings in a row, because the numbers can still be counting. */
        private <T> T steady(String problem, Function<TrapArrowScreen, Optional<T>> search) {
            AtomicReference<Optional<T>> last = new AtomicReference<>(Optional.empty());
            return waitFor(problem, screen -> {
                Optional<T> found = search.apply(screen);
                return found.equals(last.getAndSet(found)) ? found : Optional.empty();
            });
        }

        private Optional<Integer> positive(OptionalInt number) {
            return number.isPresent() && number.getAsInt() > 0 ? Optional.of(number.getAsInt()) : Optional.empty();
        }

        /** Any other page is left to the navigation of the next task. */
        void leave() {
            if (screen().isEnhancementOpen()) {
                tapInside(CLOSE);
                sleepTask(WAIT_MS);
            }
        }
    }
}
