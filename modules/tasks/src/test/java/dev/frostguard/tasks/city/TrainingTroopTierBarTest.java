package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TrainingTroopTierBarTest {

    @Test
    void towardLowerBringsLowerCardsFromTheLeft() {
        assertTrue(TrainingTroopTierBar.towardLowerFrom().getX()
                < TrainingTroopTierBar.towardLowerTo().getX());
        assertEquals(773, TrainingTroopTierBar.towardLowerFrom().getY());
        assertEquals(773, TrainingTroopTierBar.towardLowerTo().getY());
    }

    @Test
    void towardHigherIsTheOppositeOfTowardLower() {
        assertEquals(TrainingTroopTierBar.towardLowerTo(), TrainingTroopTierBar.towardHigherFrom());
        assertEquals(TrainingTroopTierBar.towardLowerFrom(), TrainingTroopTierBar.towardHigherTo());
    }
}
