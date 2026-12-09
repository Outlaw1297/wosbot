package dev.frostguard.tasks.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class HeroRecruitmentNextRunTest {

    @Test
    void aValidatedAdvancedTimerBeatsAMissingEpicRead() {
        LocalDateTime advanced = LocalDateTime.of(2026, 12, 3, 17, 0);
        LocalDateTime fallback = LocalDateTime.of(2026, 12, 3, 1, 35);

        assertSame(advanced, HeroRecruitmentNextRun.choose(advanced, null, fallback));
    }

    @Test
    void aMissingAdvancedReadDoesNotReplaceAValidatedEpicTimer() {
        LocalDateTime epic = LocalDateTime.of(2026, 12, 4, 8, 0);
        LocalDateTime fallback = LocalDateTime.of(2026, 12, 3, 1, 35);

        assertSame(epic, HeroRecruitmentNextRun.choose(null, epic, fallback));
    }

    @Test
    void bothMissesUseTheFallbackRetry() {
        LocalDateTime fallback = LocalDateTime.of(2026, 12, 3, 1, 40);

        assertSame(fallback, HeroRecruitmentNextRun.choose(null, null, fallback));
    }

    @Test
    void theEarlierValidatedTimerWins() {
        LocalDateTime advanced = LocalDateTime.of(2026, 12, 3, 17, 0);
        LocalDateTime epic = LocalDateTime.of(2026, 12, 3, 12, 0);
        LocalDateTime fallback = LocalDateTime.of(2026, 12, 3, 1, 35);

        assertEquals(epic, HeroRecruitmentNextRun.choose(advanced, epic, fallback));
    }
}
