package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.nav.SidebarDestination;
import org.junit.jupiter.api.Test;

class ResearchCenterCenteringTest {

    private static final AccountDescriptor PROFILE =
            new AccountDescriptor(999L, "Synthetic Research Center", "review", true, 0L, 0L);

    @Test
    void closesTheSidebarAndRetriesOnceWhenResearchCenterGoLeavesItOpen() {
        RecordingNavigation navigation = new RecordingNavigation();
        navigation.sidebarFailuresBeforeSuccess = 1;
        navigation.titleVisible = true;

        assertTrue(navigation.centerOnResearchCenter());
        assertEquals(2, navigation.sidebarAttempts);
        assertEquals(1, navigation.sidebarCloses);
    }

    @Test
    void stopsAfterTheSecondResearchCenterSidebarFailure() {
        RecordingNavigation navigation = new RecordingNavigation();
        navigation.sidebarFailuresBeforeSuccess = 2;
        navigation.titleVisible = true;

        assertFalse(navigation.centerOnResearchCenter());
        assertEquals(2, navigation.sidebarAttempts);
        assertEquals(1, navigation.sidebarCloses);
    }

    @Test
    void repeatsNavigationWhenTheSidebarClosesWithoutTheResearchCenterTitle() {
        RecordingNavigation navigation = new RecordingNavigation();
        navigation.titleVisibleOnAttempt = 2;

        assertTrue(navigation.centerOnResearchCenter());
        assertEquals(2, navigation.sidebarAttempts);
        assertEquals(1, navigation.sidebarCloses);
    }

    @Test
    void hopsFromWarAcademyToTheResearchCenterWhenRegularResearchIsFinished() {
        RecordingNavigation navigation = new RecordingNavigation();
        navigation.warAcademyOnFirstAttempt = true;
        navigation.hopSucceeds = true;

        assertTrue(navigation.centerOnResearchCenter());
        assertEquals(1, navigation.sidebarAttempts);
        assertEquals(1, navigation.researchCenterHops);
        assertEquals(0, navigation.sidebarCloses);
    }

    @Test
    void closesTheSidebarAndRetriesWhenTheWarAcademyHopMisses() {
        RecordingNavigation navigation = new RecordingNavigation();
        navigation.warAcademyOnFirstAttempt = true;

        assertTrue(navigation.centerOnResearchCenter());
        assertEquals(2, navigation.sidebarAttempts);
        assertEquals(1, navigation.researchCenterHops);
        assertEquals(1, navigation.sidebarCloses);
    }

    private static final class RecordingNavigation extends NavigationHelper {
        private int sidebarFailuresBeforeSuccess;
        private boolean titleVisible;
        private int titleVisibleOnAttempt;
        private int sidebarAttempts;
        private int sidebarCloses;
        private int researchCenterHops;
        private boolean warAcademyOnFirstAttempt;
        private boolean hopSucceeds;
        private boolean hopped;

        private RecordingNavigation() {
            super(null, "review", PROFILE);
        }

        @Override
        public boolean navigateToSidebarDestination(SidebarDestination destination) {
            assertEquals(SidebarDestination.RESEARCH_CENTER, destination);
            sidebarAttempts++;
            return sidebarAttempts > sidebarFailuresBeforeSuccess;
        }

        @Override
        public boolean closeSidebar() {
            sidebarCloses++;
            return true;
        }

        @Override
        String readResearchCenterTitle() {
            if (hopped && hopSucceeds) {
                return "Research Center";
            }
            if (warAcademyOnFirstAttempt && sidebarAttempts == 1 && !hopped) {
                return "WarAcademy";
            }
            if (titleVisible || (titleVisibleOnAttempt > 0 && sidebarAttempts >= titleVisibleOnAttempt)
                    || (warAcademyOnFirstAttempt && sidebarAttempts >= 2)) {
                return "Research Center";
            }
            return "";
        }

        @Override
        void tapResearchCenterBesideWarAcademy() {
            researchCenterHops++;
            hopped = true;
        }

        @Override
        void waitForResearchCenterTitle() {
            // Keep the title recheck deterministic and instant.
        }
    }
}
