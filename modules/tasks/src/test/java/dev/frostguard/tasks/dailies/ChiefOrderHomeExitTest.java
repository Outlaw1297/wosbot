package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ChiefOrderHomeExitTest {

    @Test
    void detectsChiefOrderShelfHeader() {
        assertTrue(ChiefOrderRoutine.isChiefOrderHeaderText("Chief Order"));
        assertTrue(ChiefOrderRoutine.isChiefOrderHeaderText("chieforder"));
    }

    @Test
    void rejectsHomeAndOtherScreens() {
        assertFalse(ChiefOrderRoutine.isChiefOrderHeaderText("Events"));
        assertFalse(ChiefOrderRoutine.isChiefOrderHeaderText("Top-up Center"));
        assertFalse(ChiefOrderRoutine.isChiefOrderHeaderText(""));
        assertFalse(ChiefOrderRoutine.isChiefOrderHeaderText(null));
    }
}
