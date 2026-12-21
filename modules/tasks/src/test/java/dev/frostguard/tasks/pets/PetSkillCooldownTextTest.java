package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

/** Raw strings are OCR output logged by live Pet Skills runs on 17-20 Dec 2026. */
class PetSkillCooldownTextTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 16, 40, 55);

    @Test
    void readsDetailLineTimersBehindTheLabelColon() {
        assertCooldown(":22:59:55", Duration.ofHours(22).plusMinutes(59).plusSeconds(55));
        assertCooldown("0:22:59:54", Duration.ofHours(22).plusMinutes(59).plusSeconds(54));
        assertCooldown("0:23:54:52", Duration.ofHours(23).plusMinutes(54).plusSeconds(52));
    }

    @Test
    void readsDayLongTreasureTimersOnTheDetailLine() {
        assertCooldown(":103:18:15", Duration.ofDays(1).plusHours(3).plusMinutes(18).plusSeconds(15));
        assertCooldown(":1401:15:37", Duration.ofDays(1).plusHours(1).plusMinutes(15).plusSeconds(37));
    }

    @Test
    void readsFullIconClocks() {
        assertCooldown("23:54:51", Duration.ofHours(23).plusMinutes(54).plusSeconds(51));
        assertCooldown("1d\n10:14:57", Duration.ofDays(1).plusHours(10).plusMinutes(14).plusSeconds(57));
    }

    @Test
    void rejectsClippedDetailLinesInsteadOfGuessingTheMissingDigit() {
        assertFalse(PetSkillCooldownText.isCooldown(":106:59:5"));
        assertFalse(PetSkillCooldownText.isCooldown(":1402:51:4"));
        assertFalse(PetSkillCooldownText.isCooldown(":106:12:3:"));
        assertFalse(PetSkillCooldownText.isCooldown(":1404:42:"));
    }

    @Test
    void rejectsIconFragmentsThatUsedToScheduleRunsSecondsApart() {
        for (String fragment : new String[] {"5", "30", "1", "54", "305", ":", "99:9", "999999", ""}) {
            assertFalse(PetSkillCooldownText.isCooldown(fragment), () -> "Accepted fragment: " + fragment);
        }
        assertFalse(PetSkillCooldownText.isCooldown(null));
    }

    @Test
    void readTimerSchedulesTheCooldownEndAsValidated() {
        PetSkillsRoutine.CooldownEstimate estimate = PetSkillsRoutine.estimateCooldownEnd(
                PetSkillCooldownText.parse(":103:18:15"), NOW);

        assertTrue(estimate.validated());
        assertEquals(LocalDateTime.of(2026, 12, 21, 19, 59, 10), estimate.end());
    }

    @Test
    void unreadTimerSchedulesAShortRetryThatStaysAFallback() {
        PetSkillsRoutine.CooldownEstimate estimate = PetSkillsRoutine.estimateCooldownEnd(null, NOW);

        assertFalse(estimate.validated());
        assertEquals(NOW.plusMinutes(5), estimate.end());
    }

    private static void assertCooldown(String raw, Duration expected) {
        assertTrue(PetSkillCooldownText.isCooldown(raw), () -> "Rejected: " + raw);
        assertEquals(expected, PetSkillCooldownText.parse(raw));
    }
}
