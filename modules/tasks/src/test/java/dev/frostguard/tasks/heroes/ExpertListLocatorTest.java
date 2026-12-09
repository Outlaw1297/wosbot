package dev.frostguard.tasks.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.configs.ExpertSkillItemEnum;
import dev.frostguard.api.domain.PointData;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExpertListLocatorTest {

    @Test
    void preferredSlotHintsFollowMeasuredGridOrder() {
        assertEquals(1, ExpertListLocator.preferredSlotHint(ExpertListLocator.Expert.CYRILLE));
        assertEquals(2, ExpertListLocator.preferredSlotHint(ExpertListLocator.Expert.AGNES));
        assertEquals(3, ExpertListLocator.preferredSlotHint(ExpertListLocator.Expert.ROMULUS));
        assertEquals(4, ExpertListLocator.preferredSlotHint(ExpertListLocator.Expert.HOLGER));
        assertEquals(5, ExpertListLocator.preferredSlotHint(ExpertListLocator.Expert.FABIAN));
        assertEquals(6, ExpertListLocator.preferredSlotHint(ExpertListLocator.Expert.BALDUR));
        assertNull(ExpertListLocator.preferredSlotHint(null));
    }

    @Test
    void orderByGridPositionReadsLeftToRightTopToBottom() {
        record Hit(String name, PointData point) {
        }
        List<Hit> discovered = List.of(
                new Hit("baldur", new PointData(239, 921)),
                new Hit("cyrille", new PointData(101, 774)),
                new Hit("agnes", new PointData(239, 774)),
                new Hit("fabian", new PointData(101, 921)));

        List<String> ordered = ExpertListLocator.orderByGridPosition(
                discovered,
                hit -> hit.point().getX(),
                hit -> hit.point().getY()).stream()
                .map(Hit::name)
                .toList();

        assertEquals(List.of("cyrille", "agnes", "fabian", "baldur"), ordered);
    }

    @Test
    void fromIdentifierAcceptsConfigKeysAndEnumNames() {
        assertEquals(ExpertSkillItemEnum.CYRILLE_SLOT_1,
                ExpertSkillItemEnum.fromIdentifier("cyrille_skill_1"));
        assertEquals(ExpertSkillItemEnum.AGNES_SLOT_2,
                ExpertSkillItemEnum.fromIdentifier("AGNES_SLOT_2"));
        assertNull(ExpertSkillItemEnum.fromIdentifier("not_a_skill"));
        assertNull(ExpertSkillItemEnum.fromIdentifier(null));
    }

    @Test
    void expertListPortraitAreaCoversMeasuredRows() {
        assertTrue(ExpertSkillTrainingRoutine.EXPERT_LIST_PORTRAIT_AREA.topLeft().getY() <= 774);
        assertTrue(ExpertSkillTrainingRoutine.EXPERT_LIST_PORTRAIT_AREA.bottomRight().getY() >= 921 + 131);
    }
}
