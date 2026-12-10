package dev.frostguard.data.access;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DataStoreInterruptionClassifierTest {

    @Test
    void treatsInterruptedCauseAsCancellationNotDataFault() {
        RuntimeException connectionFailure = new RuntimeException(
                "Interrupted during connection acquisition",
                new InterruptedException());

        assertTrue(DataStore.isInterruptionFailure(connectionFailure));
    }

    @Test
    void keepsRealPersistenceFailuresAsErrors() {
        RuntimeException constraintFailure = new IllegalStateException("UNIQUE constraint failed: profiles.name");

        assertFalse(DataStore.isInterruptionFailure(constraintFailure));
    }
}
