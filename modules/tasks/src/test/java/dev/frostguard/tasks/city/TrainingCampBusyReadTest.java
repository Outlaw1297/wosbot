package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.city.ConstructionBlockerRegistry.Consumer;
import dev.frostguard.tasks.city.TrainingCampBusyRead.Decision;

class TrainingCampBusyReadTest {

    @Test
    void threeExactReadsAreABusyLancerCamp() {
        Decision decision = TrainingCampBusyRead.positive("LancerCamp", "07:41:01", false);

        assertEquals(Set.of(Consumer.LANCER), decision.camps());
        assertEquals(Duration.ofHours(7).plusMinutes(41).plusSeconds(1), decision.remaining());
    }

    @Test
    void campAloneReservesEveryTrainingCamp() {
        Set<Consumer> allCamps = EnumSet.of(Consumer.INFANTRY, Consumer.LANCER, Consumer.MARKSMAN);

        assertEquals(Set.of(Consumer.INFANTRY),
                TrainingCampBusyRead.positive("Infantry Camp", "07:41:01", false).camps());
        assertEquals(Set.of(Consumer.MARKSMAN),
                TrainingCampBusyRead.positive("Marksman Campo", "07:41:01", false).camps());
        assertEquals(allCamps, TrainingCampBusyRead.positive("Camp", "07:41:01", false).camps());
        assertEquals(allCamps, TrainingCampBusyRead.positive("Campo", "07:41:01", false).camps());
    }

    @Test
    void twoOfThreeStayUnknown() {
        assertNull(TrainingCampBusyRead.positive("LancerCamp", "07:41:01", true));
        assertNull(TrainingCampBusyRead.positive("Sawmill", "07:41:01", false));
        assertNull(TrainingCampBusyRead.positive("LancerCamp", "3 07:4050", false));
        assertNull(TrainingCampBusyRead.positive("LancerCamp", "d 07:41:01", false));
        assertNull(TrainingCampBusyRead.positive("LancerCamp", "", false));
        assertNull(TrainingCampBusyRead.positive(null, "07:41:01", false));
    }

    @Test
    void aClockPastOneDayStillCounts() {
        assertEquals(Duration.ofHours(25).plusMinutes(10), TrainingCampBusyRead.fullClock("25:10:00"));
        assertNull(TrainingCampBusyRead.fullClock("07:61:01"));
    }

    @Test
    void aBusyBuildingCountdownWaitsUntilThatClock() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 10, 22, 40);

        assertEquals(Duration.ofHours(14).plusMinutes(55).plusSeconds(25),
                TrainingCampBusyRead.countdown("14:55:25"));
        assertEquals(now.plusHours(14).plusMinutes(55).plusSeconds(25),
                TrainingCampBusyRead.retryAt(now, "14:55:25"));
        assertEquals(now.plusMinutes(TrainingCampBusyRead.UNREAD_COUNTDOWN_RETRY_MINUTES),
                TrainingCampBusyRead.retryAt(now, "not a clock"));
        assertNull(TrainingCampBusyRead.fullClock("badge 14:55:25"));
    }

    @Test
    void keepsTheDayCountOfABusyBuildingCountdown() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 27, 12, 0);

        assertEquals(now.plusDays(4).plusHours(22).plusMinutes(13).plusSeconds(33),
                TrainingCampBusyRead.retryAt(now, "4d22:13:33"));
        assertEquals(Duration.ofDays(13).plusHours(23).plusMinutes(29).plusSeconds(15),
                TrainingCampBusyRead.countdown("13d 23:29:15"));
    }

    @Test
    void rejectsPartialCountdownsThatHideTheDayCount() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 27, 12, 0);

        for (String partial : new String[] {"d14:56:22", "4405:24:54", "95:33:27", "1d413:50:32", "16:24:1"}) {
            assertNull(TrainingCampBusyRead.countdown(partial), partial);
            assertEquals(now.plusMinutes(TrainingCampBusyRead.UNREAD_COUNTDOWN_RETRY_MINUTES),
                    TrainingCampBusyRead.retryAt(now, partial), partial);
        }
    }

    @Test
    void recoversOnlyALoneDroppedDayDigit() {
        assertEquals("1d14:39:47", TrainingCampBusyRead.withRecoveredDay("d14:39:47", "Id14:39:47"));
        assertEquals("1d14:39:47", TrainingCampBusyRead.withRecoveredDay("d14:39:47", "ld14:39:47"));
        assertEquals("d14:39:47", TrainingCampBusyRead.withRecoveredDay("d14:39:47", "I1d14:39:47"));
        assertEquals("d14:39:47", TrainingCampBusyRead.withRecoveredDay("d14:39:47", "Id14:39:40"));
        assertEquals("1d14:39:47", TrainingCampBusyRead.withRecoveredDay("1d14:39:47", "I1d14:39:47"));
    }
}
