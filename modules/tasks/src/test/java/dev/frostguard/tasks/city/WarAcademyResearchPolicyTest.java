package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.WarAcademyTroopFocusEnum;
import dev.frostguard.api.domain.PriorityItemData;

class WarAcademyResearchPolicyTest {

    @Test
    void fireCrystalFocusKeepsTheChosenBranch() {
        WarAcademyResearchPolicy policy = new WarAcademyResearchPolicy(
                WarAcademyTroopFocusEnum.INFANTRY,
                WarAcademyTroopFocusEnum.EVEN,
                List.of(),
                List.of(
                        new PriorityItemData("training-cost", "Training Cost", 1, true)));
        assertTrue(policy.accepts(
                WarAcademyResearchRoutine.Tree.FIRE_CRYSTAL,
                WarAcademyNodeClassifier.classify("Helios Infantry Training Cost Reduction")));
        assertFalse(policy.accepts(
                WarAcademyResearchRoutine.Tree.FIRE_CRYSTAL,
                WarAcademyNodeClassifier.classify("Helios Marksman Training Cost Reduction")));
    }

    @Test
    void flamePolicyHonorsTroopFocusStatEnableAndSpecialEnable() {
        WarAcademyResearchPolicy policy = new WarAcademyResearchPolicy(
                WarAcademyTroopFocusEnum.EVEN,
                WarAcademyTroopFocusEnum.MARKSMAN,
                List.of(
                        new PriorityItemData("attack", "Attack", 1, true),
                        new PriorityItemData("health", "Health", 2, false)),
                List.of(
                        new PriorityItemData("starfire", "Marksman Starfire", 1, true),
                        new PriorityItemData("training-cost", "Training Cost", 2, false)));

        assertTrue(policy.accepts(
                WarAcademyResearchRoutine.Tree.FLAME,
                WarAcademyNodeClassifier.classify("Molten Blades I Marksman Attack")));
        assertFalse(policy.accepts(
                WarAcademyResearchRoutine.Tree.FLAME,
                WarAcademyNodeClassifier.classify("Molten Plating I Marksman Health")));
        assertFalse(policy.accepts(
                WarAcademyResearchRoutine.Tree.FLAME,
                WarAcademyNodeClassifier.classify("Molten Blades I Infantry Attack")));
        assertTrue(policy.accepts(
                WarAcademyResearchRoutine.Tree.FLAME,
                WarAcademyNodeClassifier.classify("Starfire")));
        assertFalse(policy.accepts(
                WarAcademyResearchRoutine.Tree.FLAME,
                WarAcademyNodeClassifier.classify("Exalted Marksman Training Cost Reduction")));
        assertTrue(policy.rank(
                WarAcademyResearchRoutine.Tree.FLAME,
                WarAcademyNodeClassifier.classify("Molten Blades I Marksman Attack"))
                < policy.rank(
                        WarAcademyResearchRoutine.Tree.FLAME,
                        WarAcademyNodeClassifier.classify("Starfire")));
    }
}
