package dev.frostguard.vision.convert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class GameTimeUtilsTest {

    @Test
    void acceptsDayQualifierSplitAcrossLines() {
        String timer = "1d\n10:14:57";

        assertTrue(GameTimeUtils.isAcceptedFormat(timer));
        assertEquals(
                Duration.ofDays(1).plusHours(10).plusMinutes(14).plusSeconds(57),
                GameTimeUtils.parseDuration(timer));
    }

    @Test
    void readsADayTimerWhenTheDayLetterIsMisread() {
        Duration expected = Duration.ofDays(1).plusHours(3).plusMinutes(49).plusSeconds(49);

        assertTrue(GameTimeUtils.isAcceptedFormat("1403:49:49"));
        assertEquals(expected, GameTimeUtils.parseDuration("1403:49:49"));
        assertEquals(expected, GameTimeUtils.parseDuration("103:49:49"));
        assertEquals(
                Duration.ofDays(1).plusHours(3).plusMinutes(25).plusSeconds(57),
                GameTimeUtils.parseDuration("Id 03:25:57"));
        assertEquals(
                Duration.ofDays(1).plusHours(3).plusMinutes(25).plusSeconds(57),
                GameTimeUtils.parseDuration("1d 03:25:57"));
        assertEquals(Duration.ofHours(12).plusMinutes(34).plusSeconds(56),
                GameTimeUtils.parseDuration("12:34:56"));
        assertEquals(
                Duration.ofDays(114).plusHours(15).plusMinutes(3).plusSeconds(30),
                GameTimeUtils.parseDuration("114d 15:03:30"));
        assertTrue(GameTimeUtils.isAcceptedFormat("114d 15:03:30"));
    }

    @Test
    void formatsDurationsOfADayOrMoreWithADayCount() {
        assertEquals("4 days 04:46:55", GameTimeUtils.formatDuration(
                Duration.ofDays(4).plusHours(4).plusMinutes(46).plusSeconds(55)));
        assertEquals("2 days 02:23:27", GameTimeUtils.formatDuration(
                Duration.ofHours(50).plusMinutes(23).plusSeconds(27)));
        assertEquals("1 day 00:00:00", GameTimeUtils.formatDuration(Duration.ofDays(1)));
        assertEquals("00:30:00", GameTimeUtils.formatDuration(Duration.ofMinutes(30)));
    }

    @Test
    void formatsSingularAndPluralDaysGrammatically() {
        assertTrue(GameTimeUtils.formatCountdown(LocalDateTime.now().plusDays(1).plusMinutes(1))
                .startsWith("1 day "));
        assertTrue(GameTimeUtils.formatCountdown(LocalDateTime.now().plusDays(2).plusMinutes(1))
                .startsWith("2 days "));
    }
}
