package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FurnaceCenterTest {

    @Test
    void theFurnaceTapIsTheMiddleOfTheCityBuilding() {
        int x = PrioritiseFurnaceRoutine.FURNACE_CENTER.getX();
        int y = PrioritiseFurnaceRoutine.FURNACE_CENTER.getY();
        assertTrue(x >= 264 && x <= 452, "furnace x " + x);
        assertTrue(y >= 445 && y <= 774, "furnace y " + y);
        assertTrue(Math.abs(x - 360) <= 20, "furnace x " + x);
        assertTrue(Math.abs(y - 610) <= 40, "furnace y " + y);
    }
}
