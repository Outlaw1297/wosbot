package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TundraTruckAlreadySelectedTest {

    @Test
    void detectsTundraTruckScreenWhenTabIsAlreadySelected() {
        assertTrue(TundraTruckEventRoutine.isTundraTruckScreenText("My Truck", ""));
        assertTrue(TundraTruckEventRoutine.isTundraTruckScreenText("", "Remaining Departures: 4/4"));
        assertTrue(TundraTruckEventRoutine.isTundraTruckScreenText("my truck", "Reset in 12:33:21"));
    }

    @Test
    void rejectsOtherEventScreens() {
        assertFalse(TundraTruckEventRoutine.isTundraTruckScreenText("Alliance Showdown", "Stage 1"));
        assertFalse(TundraTruckEventRoutine.isTundraTruckScreenText(null, null));
        assertFalse(TundraTruckEventRoutine.isTundraTruckScreenText("", ""));
    }

    @Test
    void detectsKingOfIcefieldBodyAsNonTundraEvent() {
        assertTrue(TundraTruckEventRoutine.isNonTundraEventBodyText(
                "King of Icefield", "Stage 1: City Construction"));
        assertTrue(TundraTruckEventRoutine.isNonTundraEventBodyText("Crazy Joe", ""));
        assertFalse(TundraTruckEventRoutine.isNonTundraEventBodyText("My Truck", "Remaining Departures: 4/4"));
        assertFalse(TundraTruckEventRoutine.isNonTundraEventBodyText("", ""));
    }
}
