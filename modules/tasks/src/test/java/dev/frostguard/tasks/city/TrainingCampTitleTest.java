package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TrainingCampTitleTest {

    @Test
    void matchesTheRequestedCampNameInsideTheTitle() {
        assertTrue(TrainingRoutine.campTitleIndicates("MARKSMAN", "Hardy Marksman"));
        assertTrue(TrainingRoutine.campTitleIndicates("LANCER", "Heroic Lancer"));
        assertTrue(TrainingRoutine.campTitleIndicates("INFANTRY", "Hardy Infantry"));
    }

    @Test
    void rejectsThePreviousCampTitleAfterAMissedTabSwitch() {
        assertFalse(TrainingRoutine.campTitleIndicates("MARKSMAN", "Hardy Infantry"));
        assertFalse(TrainingRoutine.campTitleIndicates("MARKSMAN", "Heroic Lancer"));
        assertFalse(TrainingRoutine.campTitleIndicates("MARKSMAN", null));
        assertFalse(TrainingRoutine.campTitleIndicates("MARKSMAN", " "));
    }
}
