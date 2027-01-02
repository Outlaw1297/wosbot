package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.FlameTechStatEnum;
import dev.frostguard.api.configs.WarAcademySpecialSkillEnum;
import dev.frostguard.api.configs.WarAcademyTroopFocusEnum;

class WarAcademyNodeClassifierTest {

    @Test
    void classifiesFireCrystalSpecialsAndTroopBranches() {
        WarAcademyNodeClassifier.Node training = WarAcademyNodeClassifier.classify(
                "Helios Marksman Training Helios Marksman Training Cost Reduction");
        assertEquals(WarAcademyTroopFocusEnum.MARKSMAN, training.troop());
        assertEquals(WarAcademySpecialSkillEnum.TRAINING_COST, training.special());

        WarAcademyNodeClassifier.Node healing = WarAcademyNodeClassifier.classify(
                "Helios Marksman Healing Helios Marksman Healing Cost Reduction");
        assertEquals(WarAcademySpecialSkillEnum.HEALING_RESOURCE_COST, healing.special());

        WarAcademyNodeClassifier.Node firstAid = WarAcademyNodeClassifier.classify(
                "Helios Marksman First Aid Helios Marksman Healing Time Reduction");
        assertEquals(WarAcademySpecialSkillEnum.HEALING_TIME, firstAid.special());
    }

    @Test
    void classifiesFlameStatsAndNamedMiddleSkills() {
        assertEquals(FlameTechStatEnum.ATTACK,
                WarAcademyNodeClassifier.classify("Molten Blades I Infantry Attack").stat());
        assertEquals(FlameTechStatEnum.LETHALITY,
                WarAcademyNodeClassifier.classify("Molten Guard I Infantry Lethality").stat());
        assertEquals(FlameTechStatEnum.HEALTH,
                WarAcademyNodeClassifier.classify("Molten Plating I Infantry Health").stat());
        assertEquals(FlameTechStatEnum.DEFENSE,
                WarAcademyNodeClassifier.classify("Molten Shields I Infantry Defense").stat());
        assertEquals(WarAcademySpecialSkillEnum.STARFIRE,
                WarAcademyNodeClassifier.classify("Starfire").special());
        assertEquals(WarAcademySpecialSkillEnum.STARFIRE,
                WarAcademyNodeClassifier.classify("Marksman Starfire").special());
        assertEquals(WarAcademySpecialSkillEnum.INDOMITABLE_WALL,
                WarAcademyNodeClassifier.classify("Indomitable Wall").special());
        assertEquals(WarAcademySpecialSkillEnum.MERIDIAN_PHALANX,
                WarAcademyNodeClassifier.classify("Meridian Phalanx").special());
        assertEquals(WarAcademySpecialSkillEnum.SOLAR_SUPREMACY,
                WarAcademyNodeClassifier.classify("Solar Supremacy").special());
        assertEquals(WarAcademyTroopFocusEnum.MARKSMAN,
                WarAcademyNodeClassifier.classify("Exalted Marksman First Aid Healing Time Reduction").troop());
        assertNull(WarAcademyNodeClassifier.classify("Molten Blades I Infantry Attack").special());
    }
}
