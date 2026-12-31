package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;

class ChiefOrderRoutineTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 9, 13, 44);

    @Test
    void crunchTimeStillOccupiedByUrgentMobilizationWaitsWithoutEnacting() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_CRUNCH_TIME,
                ChiefOrderRoutine.ChiefOrderType.CRUNCH_TIME,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON,
                        TemplatesEnum.CHIEF_ORDER_URGENT_MOBILISATION));

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(12)), routine.scheduledTimes);
        assertEquals(1, routine.backPresses);
        assertEquals(0, routine.captionReads);
        assertFalse(routine.searched(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        assertTrue(routine.infoContains("has not upgraded to Crunch Time"));
        assertTrue(routine.infoContains("Order was not enacted"));
        assertTrue(routine.infoContains("Next check at " + NOW.plusHours(12)));
        assertFalse(routine.infoContains("activated finished cleanly"));
    }

    @Test
    void urgentMobilizationAlreadyUpgradedToCrunchTimeWaitsWithoutEnacting() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_URGENT_MOBILIZATION,
                ChiefOrderRoutine.ChiefOrderType.URGENT_MOBILIZATION,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON,
                        TemplatesEnum.CHIEF_ORDER_CRUNCH_TIME));

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(8)), routine.scheduledTimes);
        assertEquals(1, routine.backPresses);
        assertFalse(routine.searched(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        assertTrue(routine.infoContains("upgraded past Urgent Mobilization"));
        assertTrue(routine.infoContains("Order was not enacted"));
        assertFalse(routine.infoContains("activated finished cleanly"));
    }

    @Test
    void crunchTimeNameplateStillShowsUrgentMobilizationWhenTheIconIsCovered() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_CRUNCH_TIME,
                ChiefOrderRoutine.ChiefOrderType.CRUNCH_TIME,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON));
        routine.captions[0] = "Urgent Mobilization";

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(12)), routine.scheduledTimes);
        assertEquals(1, routine.backPresses);
        assertEquals(1, routine.captionReads);
        assertFalse(routine.searched(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        assertTrue(routine.infoContains("has not upgraded to Crunch Time"));
        assertTrue(routine.infoContains("Order was not enacted"));
        assertFalse(routine.infoContains("activated finished cleanly"));
    }

    @Test
    void advancedTrainingStillOccupiedByProductivityDayWaitsWithoutEnacting() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_ADVANCED_TRAINING,
                ChiefOrderRoutine.ChiefOrderType.ADVANCED_TRAINING,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON));
        routine.captions[4] = "Productivity Day";

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(12)), routine.scheduledTimes);
        assertEquals(1, routine.backPresses);
        assertEquals(5, routine.captionReads);
        assertEquals(0, routine.bookOpens);
        assertFalse(routine.searched(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        assertTrue(routine.infoContains("has not upgraded to Advanced Training"));
        assertTrue(routine.infoContains("Order was not enacted"));
        assertFalse(routine.infoContains("activated finished cleanly"));
    }

    @Test
    void productivityDayAlreadyUpgradedToAdvancedTrainingWaitsWithoutEnacting() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_PRODUCTIVITY_DAY,
                ChiefOrderRoutine.ChiefOrderType.PRODUCTIVITY_DAY,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON,
                        TemplatesEnum.CHIEF_ORDER_ADVANCED_TRAINING));

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(12)), routine.scheduledTimes);
        assertEquals(1, routine.backPresses);
        assertEquals(0, routine.captionReads);
        assertTrue(routine.infoContains("upgraded past Productivity Day"));
        assertTrue(routine.infoContains("Order was not enacted"));
        assertFalse(routine.infoContains("activated finished cleanly"));
    }

    @Test
    void nameplateReadingIgnoresUnrelatedShelfLabels() {
        assertTrue(ChiefOrderShelfNames.mentions(
                "Urgent Mobilization", ChiefOrderRoutine.ChiefOrderType.URGENT_MOBILIZATION));
        assertFalse(ChiefOrderShelfNames.mentions(
                "wy Rush Job SS", ChiefOrderRoutine.ChiefOrderType.URGENT_MOBILIZATION));
        assertFalse(ChiefOrderShelfNames.mentions(
                "wy Rush Job SS", ChiefOrderRoutine.ChiefOrderType.CRUNCH_TIME));
        assertTrue(ChiefOrderShelfNames.mentions(
                "Crunch Time", ChiefOrderRoutine.ChiefOrderType.CRUNCH_TIME));
        assertTrue(ChiefOrderShelfNames.mentions(
                "Comprehensive Care", ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE));
        assertFalse(ChiefOrderShelfNames.mentions(
                "Double Time", ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE));
        assertTrue(ChiefOrderShelfNames.mentionsFestivities("Festivities"));
        assertFalse(ChiefOrderShelfNames.mentions(
                "Festivities", ChiefOrderRoutine.ChiefOrderType.DAWN_ALLIANCE_COMMENDATION));
        assertFalse(ChiefOrderShelfNames.mentionsFestivities("Dawn Alliance Commendation"));
    }

    @Test
    void dawnAllianceCommendationStillOccupiedByFestivitiesWaitsWithoutEnacting() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_DAWN_ALLIANCE_COMMENDATION,
                ChiefOrderRoutine.ChiefOrderType.DAWN_ALLIANCE_COMMENDATION,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON));
        routine.captions[5] = "Festivities";

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(12)), routine.scheduledTimes);
        assertEquals(1, routine.backPresses);
        assertEquals(6, routine.captionReads);
        assertEquals(0, routine.bookOpens);
        assertEquals(1, routine.taps);
        assertFalse(routine.searched(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        assertTrue(routine.infoContains("Festivities is still present"));
        assertTrue(routine.infoContains("has not upgraded to Dawn Alliance Commendation"));
        assertTrue(routine.infoContains("Order was not enacted"));
        assertTrue(routine.infoContains("Next check at " + NOW.plusHours(12)));
        assertFalse(routine.infoContains("activated finished cleanly"));
    }

    @Test
    void comprehensiveCareOpensFromTheNameplateAndLeavesAGreyEnactUnused() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON,
                        TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        routine.captions[0] = "Urgent Mobilization";
        routine.captions[1] = "Rush Job";
        routine.captions[2] = "Comprehensive Care";
        routine.enactStatus = "No sick Survivors in the City";
        routine.enactEnabled = false;

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusMinutes(60)), routine.scheduledTimes);
        assertEquals(1, routine.bookOpens);
        assertEquals(1, routine.taps);
        assertEquals(1, routine.backPresses);
        assertEquals(9, routine.captionReads);
        assertTrue(routine.searched(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        assertTrue(routine.infoContains("nameplate matched"));
        assertTrue(routine.infoContains("no sick survivors"));
        assertTrue(routine.infoContains("Order was not enacted"));
        assertFalse(routine.infoContains("activated finished cleanly"));
    }

    @Test
    void comprehensiveCareOpensTheBookAgainWhenTheShelfStaysVisible() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON,
                        TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        routine.captions[2] = "Comprehensive Care";
        routine.captionsStayVisible = true;
        routine.enactStatus = "No sick Survivors in the City";
        routine.enactEnabled = false;

        routine.execute();

        assertEquals(2, routine.bookOpens);
        assertTrue(routine.infoContains("Opening it again"));
        assertTrue(routine.infoContains("Order was not enacted"));
    }

    @Test
    void comprehensiveCareStillEnactsWhenTheControlIsBlue() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON,
                        TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        routine.captions[0] = "Comprehensive Care";
        routine.enactStatus = "No sick Survivors in the City";
        routine.enactEnabled = true;

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(4)), routine.scheduledTimes);
        assertEquals(1, routine.bookOpens);
        assertEquals(2, routine.taps);
        assertEquals(7, routine.captionReads);
        assertTrue(routine.infoContains("activated finished cleanly"));
    }

    @Test
    void missingCrunchTimeWithoutItsPredecessorStaysAnUnavailableRetry() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_CRUNCH_TIME,
                ChiefOrderRoutine.ChiefOrderType.CRUNCH_TIME,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON));

        routine.execute();

        assertEquals(List.of(NOW.plusMinutes(10)), routine.scheduledTimes);
        assertTrue(routine.warningContains("button not detected or currently on cooldown"));
        assertTrue(routine.warningContains("Routine pass did not complete"));
        assertFalse(routine.infoContains("Order was not enacted"));
        assertFalse(routine.infoContains("activated finished cleanly"));
        assertEquals(0, routine.backPresses);
        assertTrue(routine.searched(TemplatesEnum.CHIEF_ORDER_URGENT_MOBILISATION));
        assertEquals(6, routine.captionReads);
        assertFalse(routine.searched(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
    }

    @Test
    void levelPairedOrderMissingFromAReadableShelfIsOnlyInformational() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_CRUNCH_TIME,
                ChiefOrderRoutine.ChiefOrderType.CRUNCH_TIME,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON));
        routine.captions[1] = "Rush Job";
        routine.captions[2] = "Comprehensive Care";

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(12)), routine.scheduledTimes);
        assertTrue(routine.infoContains("Crunch Time is not on this shelf."));
        assertFalse(routine.searched(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
    }

    @Test
    void orderSharedByBothShelvesStaysAWarningWhenMissing() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON));
        routine.captions[0] = "Crunch Time";
        routine.captions[1] = "Rush Job";

        routine.execute();

        assertEquals(1, routine.warnings.size());
        assertEquals(List.of(NOW.plusMinutes(10)), routine.scheduledTimes);
    }

    @Test
    void refusesQueuedHomeScreenTaps() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON));

        assertFalse(routine.acceptsInjections());
    }

    @Test
    void returnsToTheShelfWhenAnotherOrderPageIsOpen() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON,
                        TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        routine.titles.add("Festivities");
        routine.titles.add("Comprehensive Care");
        routine.revealAfterBack = TemplatesEnum.CHIEF_ORDER_COMPREHENSIVE_CARE;

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(4)), routine.scheduledTimes);
        assertEquals(3, routine.taps);
        assertEquals(2, routine.backPresses);
        assertEquals(0, routine.captionReads);
    }

    @Test
    void reselectsWhenADifferentOrderPageOpens() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON,
                        TemplatesEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                        TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        routine.titles.add("Festivities");
        routine.titles.add("Comprehensive Care");

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NOW.plusHours(4)), routine.scheduledTimes);
        assertEquals(4, routine.taps);
        assertEquals(2, routine.backPresses);
    }

    @Test
    void neverEnactsADifferentOrderPage() {
        ShelfProbe routine = new ShelfProbe(
                TpDailyTaskEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                ChiefOrderRoutine.ChiefOrderType.COMPREHENSIVE_CARE,
                EnumSet.of(TemplatesEnum.CHIEF_ORDER_MENU_BUTTON,
                        TemplatesEnum.CHIEF_ORDER_COMPREHENSIVE_CARE,
                        TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        routine.titles.add("Festivities");
        routine.titles.add("Festivities");

        routine.execute();

        assertEquals(List.of(NOW.plusMinutes(10)), routine.scheduledTimes);
        assertFalse(routine.searched(TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON));
        assertEquals(3, routine.taps);
        assertEquals(1, routine.backPresses);
        assertEquals(1, routine.warnings.size());
    }

    private static final class ShelfProbe extends ChiefOrderRoutine {
        private final Deque<String> titles = new ArrayDeque<>();
        private TemplatesEnum revealAfterBack;
        private final Set<TemplatesEnum> present;
        private final List<TemplatesEnum> searches = new ArrayList<>();
        private final List<LocalDateTime> scheduledTimes = new ArrayList<>();
        private final List<String> infos = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private final String[] captions = new String[] {"", "", "", "", "", ""};
        private String enactStatus = "";
        private boolean enactEnabled = true;
        private int backPresses;
        private int captionReads;
        private int bookOpens;
        private int taps;
        private boolean captionsStayVisible;

        private ShelfProbe(TpDailyTaskEnum task, ChiefOrderType type, Set<TemplatesEnum> present) {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L), task, type);
            this.present = present;
        }

        @Override
        ImageSearchResultData locateShelfIcon(TemplatesEnum template) {
            searches.add(template);
            boolean found = present.contains(template);
            return new ImageSearchResultData(
                    found,
                    found ? new PointData(180, 325) : null,
                    found ? 100.0 : 0.0);
        }

        @Override
        String readDetailTitle() {
            return titles.isEmpty() ? "" : titles.removeFirst();
        }

        @Override
        String readShelfCaption(int index) {
            captionReads++;
            return captions[index];
        }

        @Override
        LocalDateTime currentTime() {
            return NOW;
        }

        @Override
        void openShelfBook(PointData point) {
            bookOpens++;
            if (bookOpens == 1 && captionsStayVisible) {
                return;
            }
            java.util.Arrays.fill(captions, "");
        }

        @Override
        String readEnactStatus() {
            return enactStatus;
        }

        @Override
        boolean enactControlEnabled(ImageSearchResultData button) {
            return enactEnabled;
        }

        @Override
        public boolean tapInside(ImageSearchResultData result) {
            if (result != null && result.isFound()) {
                taps++;
                return true;
            }
            return false;
        }

        @Override
        public void pressBack() {
            backPresses++;
            if (revealAfterBack != null) {
                present.add(revealAfterBack);
            }
        }

        @Override
        protected void returnToCityHome() {
            // ShelfProbe covers selection/enact only; Home recovery is out of scope here.
        }

        @Override
        protected void sleepTask(long millis) {
        }

        @Override
        public void reschedule(LocalDateTime rescheduledTime) {
            scheduledTimes.add(rescheduledTime);
        }

        @Override
        public void logInfo(String message) {
            infos.add(message);
        }

        @Override
        public void logWarning(String message) {
            warnings.add(message);
        }

        @Override
        public void logError(String message) {
            warnings.add(message);
        }

        private boolean searched(TemplatesEnum template) {
            return searches.contains(template);
        }

        private boolean infoContains(String text) {
            return infos.stream().anyMatch(message -> message.contains(text));
        }

        private boolean warningContains(String text) {
            return warnings.stream().anyMatch(message -> message.contains(text));
        }
    }
}
