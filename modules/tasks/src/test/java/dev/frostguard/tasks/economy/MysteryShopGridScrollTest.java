package dev.frostguard.tasks.economy;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MysteryShopGridScrollTest {

    @Test
    void theRevealDragStartsOnTheCardRowsAndMovesUpward() {
        int startY = MysteryShopRoutine.SWIPE_START.getY();
        int endY = MysteryShopRoutine.SWIPE_END.getY();
        assertTrue(startY >= 700 && startY <= 1000, "startY=" + startY);
        assertTrue(endY < startY);
        assertTrue(startY < 1180);
        assertTrue(MysteryShopRoutine.SWIPE_DURATION_MS >= 400);
    }
}
