package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class HeroMissionPreviewTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 9, 20, 14);

    @Test
    void comingSoonHeadingWaitsUntilTheClockPlusAMinute() {
        assertTrue(HeroMissionPreview.comingSoon("Event Coming Soon"));
        assertTrue(HeroMissionPreview.comingSoon("Event Commg Soon"));
        assertFalse(HeroMissionPreview.comingSoon("Help Gregory to capture the Reapers"));
        assertFalse(HeroMissionPreview.comingSoon(null));
        assertEquals(NOW.plusHours(20).plusMinutes(46).plusSeconds(69),
                HeroMissionPreview.nextCheck(NOW, "20:46:09"));
    }

    @Test
    void unreadableComingSoonClockUsesAShortRecheck() {
        assertEquals(NOW.plusMinutes(30), HeroMissionPreview.nextCheck(NOW, "soon"));
        assertEquals(NOW.plusMinutes(30), HeroMissionPreview.nextCheck(NOW, "99:00:00"));
    }
}
