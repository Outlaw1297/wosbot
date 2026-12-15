package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EventsPanelHeaderTest {

    @Test
    void detectsEventsAndTopUpHeaders() {
        assertTrue(NavigationHelper.headerTextContains("Events", "event"));
        assertTrue(NavigationHelper.headerTextContains("Top-up Center", "topup"));
        assertTrue(NavigationHelper.headerTextContains("Top-up Center", "top-up"));
    }

    @Test
    void rejectsMismatchedHeaders() {
        assertFalse(NavigationHelper.headerTextContains("Top-up Center", "event"));
        assertFalse(NavigationHelper.headerTextContains("Events", "topup"));
        assertFalse(NavigationHelper.headerTextContains("", "event"));
        assertFalse(NavigationHelper.headerTextContains(null, "event"));
    }

    @Test
    void blankHeaderIsNotTreatedAsWrongPanel() {
        assertFalse(NavigationHelper.looksLikeWrongEventsPanel(""));
        assertFalse(NavigationHelper.looksLikeWrongEventsPanel(null));
        assertFalse(NavigationHelper.looksLikeWrongEventsPanel("Events"));
        assertTrue(NavigationHelper.looksLikeWrongEventsPanel("Top-up Center"));
        assertTrue(NavigationHelper.looksLikeWrongEventsPanel("Deals"));
    }

    @Test
    void detectsAlreadyVisibleTundraContent() {
        assertTrue(NavigationHelper.tundraTruckContentText("My Truck", "Remaining Departures: 4/4"));
        assertTrue(NavigationHelper.tundraTruckContentText("", "Remaining Departures 3/4"));
        assertFalse(NavigationHelper.tundraTruckContentText("Winter Siege", "Trade Time"));
    }
}
