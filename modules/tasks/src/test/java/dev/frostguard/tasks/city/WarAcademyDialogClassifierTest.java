package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WarAcademyDialogClassifierTest {

    @Test
    void classifiesStartableMaxedPrerequisiteAndInsufficientDialogs() {
        assertEquals(WarAcademyDialogClassifier.State.STARTABLE,
                WarAcademyDialogClassifier.classify(true, false, "Level 7 Research"));
        assertEquals(WarAcademyDialogClassifier.State.PREREQUISITE_BLOCKED,
                WarAcademyDialogClassifier.classify(false, false, "Research Cost Molten Blades II Lv. 30 Go"));
        assertEquals(WarAcademyDialogClassifier.State.MAXED,
                WarAcademyDialogClassifier.classify(false, false, "Tech level maxed!"));
        assertEquals(WarAcademyDialogClassifier.State.PREREQUISITE_BLOCKED,
                WarAcademyDialogClassifier.classify(false, false, "Molten Blades II Lv. 30 Go"));
        assertEquals(WarAcademyDialogClassifier.State.INSUFFICIENT,
                WarAcademyDialogClassifier.classify(false, true, "Obtain more"));
        assertEquals(WarAcademyDialogClassifier.State.UNKNOWN,
                WarAcademyDialogClassifier.classify(false, false, ""));
    }
}
