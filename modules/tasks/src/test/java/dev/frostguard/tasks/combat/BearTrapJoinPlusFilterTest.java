package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.ImageSearchResultData;

class BearTrapJoinPlusFilterTest {

    @Test
    void rejectsGreyAlreadyJoinedPlusAndSelectsGreenActivePlus() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = frame.createGraphics();
        // Grey disabled '+' button (already joined) centered at (640, 390)
        g.setColor(new Color(115, 118, 122));
        g.fillRect(615, 365, 50, 50);
        g.setColor(Color.WHITE);
        g.fillRect(635, 375, 10, 30);
        g.fillRect(625, 385, 30, 10);

        // Vivid green active '+' button centered at (640, 620)
        g.setColor(new Color(38, 188, 92));
        g.fillRect(615, 595, 50, 50);
        g.setColor(Color.WHITE);
        g.fillRect(635, 605, 10, 30);
        g.fillRect(625, 615, 30, 10);
        g.dispose();

        ImageSearchResultData greyHit = ImageSearchResultData.hit(640, 390, 96.0, 50, 50);
        ImageSearchResultData greenHit = ImageSearchResultData.hit(640, 620, 99.0, 50, 50);

        assertFalse(BearTrapRoutine.isGreenJoinPlus(frame, greyHit));
        assertTrue(BearTrapRoutine.isGreenJoinPlus(frame, greenHit));

        assertEquals(List.of(greenHit), BearTrapRoutine.greenJoinPluses(frame, List.of(greyHit, greenHit)));
        assertTrue(BearTrapRoutine.greenJoinPluses(frame, List.of(greyHit)).isEmpty());
    }

    @Test
    void listsOpenRalliesFromTopToBottomWhateverTheirMatchScore() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = frame.createGraphics();
        g.setColor(new Color(38, 188, 92));
        g.fillRect(615, 365, 50, 50);
        g.fillRect(615, 595, 50, 50);
        g.dispose();
        ImageSearchResultData upper = ImageSearchResultData.hit(640, 390, 92.0, 50, 50);
        ImageSearchResultData lower = ImageSearchResultData.hit(640, 620, 99.0, 50, 50);

        assertEquals(List.of(upper, lower), BearTrapRoutine.greenJoinPluses(frame, List.of(lower, upper)));
    }

    @Test
    void midWindowFailureDoesNotAdvanceScheduleByTwoDays() {
        java.time.LocalDateTime start = java.time.LocalDateTime.of(2026, 12, 10, 1, 50);
        java.time.LocalDateTime active = java.time.LocalDateTime.of(2026, 12, 10, 2, 0);
        java.time.LocalDateTime end = java.time.LocalDateTime.of(2026, 12, 10, 2, 30);
        BearTrapRoutine.TrapTimingShape timing = new BearTrapRoutine.TrapTimingShape(start, active, end);

        assertFalse(BearTrapRoutine.shouldAdvanceToNextTrapWindow(
                false, timing, java.time.LocalDateTime.of(2026, 12, 10, 1, 57)));
        assertTrue(BearTrapRoutine.shouldAdvanceToNextTrapWindow(
                true, timing, java.time.LocalDateTime.of(2026, 12, 10, 2, 30)));
        assertTrue(BearTrapRoutine.shouldAdvanceToNextTrapWindow(
                false, timing, java.time.LocalDateTime.of(2026, 12, 10, 2, 31)));
    }
}
