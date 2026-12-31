package dev.frostguard.tasks.pets;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PetAdventurePowerGateTest {

    @Test
    void recognizesInsufficientPowerRequirementLine() {
        assertTrue(PetAdventureDecisions.insufficientPetPower(
                "300,000 Pet Power required! Current: 60,480"));
        assertTrue(PetAdventureDecisions.insufficientPetPower(
                "Insufficien t Power"));
    }

    @Test
    void rejectsUnrelatedSelectPetText() {
        assertFalse(PetAdventureDecisions.insufficientPetPower("Select Pet"));
        assertFalse(PetAdventureDecisions.insufficientPetPower(""));
        assertFalse(PetAdventureDecisions.insufficientPetPower(null));
    }

    @Test
    void recognizesTheBusyPetHint() {
        assertTrue(PetAdventureDecisions.petAdventuringElsewhere("This pet is adventuring elsewhere."));
        assertTrue(PetAdventureDecisions.petAdventuringElsewhere("This pet is adventuring else where"));
    }

    @Test
    void keepsThePowerGateApartFromTheBusyPetHint() {
        assertFalse(PetAdventureDecisions.petAdventuringElsewhere(
                "300,000 Pet Power required! Current: 60,480"));
        assertFalse(PetAdventureDecisions.petAdventuringElsewhere("In Adventure"));
        assertFalse(PetAdventureDecisions.petAdventuringElsewhere(""));
        assertFalse(PetAdventureDecisions.petAdventuringElsewhere(null));
    }
}
