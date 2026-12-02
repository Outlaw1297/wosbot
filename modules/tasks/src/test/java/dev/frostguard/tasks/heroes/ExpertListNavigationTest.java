package dev.frostguard.tasks.heroes;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExpertListNavigationTest {

    @Test
    void expertListIsTheHatButtonAndNotTheLearnBook() {
        int x = (ExpertSkillTrainingRoutine.EXPERT_LIST_BUTTON.topLeft().getX()
                + ExpertSkillTrainingRoutine.EXPERT_LIST_BUTTON.bottomRight().getX()) / 2;
        int y = (ExpertSkillTrainingRoutine.EXPERT_LIST_BUTTON.topLeft().getY()
                + ExpertSkillTrainingRoutine.EXPERT_LIST_BUTTON.bottomRight().getY()) / 2;
        assertTrue(x >= 260 && x <= 330);
        assertTrue(y >= 1165 && y <= 1235);
        assertTrue(y > 1100);
    }
}
