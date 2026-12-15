package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExplorationStartupRecoveryTest {

    @Test
    void detectsExplorationHeader() {
        assertTrue(InitializeRoutine.isExplorationHeaderText("Exploration"));
        assertTrue(InitializeRoutine.isExplorationHeaderText("  EXPLORATION  "));
    }

    @Test
    void rejectsNonExplorationHeaders() {
        assertFalse(InitializeRoutine.isExplorationHeaderText("Events"));
        assertFalse(InitializeRoutine.isExplorationHeaderText("Chief Order"));
        assertFalse(InitializeRoutine.isExplorationHeaderText(""));
        assertFalse(InitializeRoutine.isExplorationHeaderText(null));
    }
}
