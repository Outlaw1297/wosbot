package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WarAcademyBadgeParserTest {

    @Test
    void parsesIncompleteFractionsAndIgnoresMax() {
        assertEquals(7, WarAcademyBadgeParser.parse("7/10").orElseThrow().current());
        assertTrue(WarAcademyBadgeParser.parse("7/10").orElseThrow().incomplete());
        assertFalse(WarAcademyBadgeParser.parse("10/10").orElseThrow().incomplete());
        assertTrue(WarAcademyBadgeParser.maxed("MAX"));
        assertTrue(WarAcademyBadgeParser.parse("MAX").isEmpty());
        assertEquals(0, WarAcademyBadgeParser.parse("0 50").orElseThrow().current());
        assertEquals(50, WarAcademyBadgeParser.parse("30/50").orElseThrow().maximum());
        assertTrue(WarAcademyBadgeParser.parse("0/152").isEmpty());
        assertEquals(2, WarAcademyBadgeParser.parse("72/10a").orElseThrow().current());
        assertEquals(7, WarAcademyBadgeParser.parse("710").orElseThrow().current());
        assertEquals(50, WarAcademyBadgeParser.parse("3050").orElseThrow().maximum());
    }

    @Test
    void parsesFlameTechSkillAndMoltenIBadges() {
        assertEquals(3, WarAcademyBadgeParser.parse("0/3").orElseThrow().maximum());
        assertTrue(WarAcademyBadgeParser.parse("1/3").orElseThrow().incomplete());
        assertFalse(WarAcademyBadgeParser.parse("3/3").orElseThrow().incomplete());
        assertEquals(20, WarAcademyBadgeParser.parse("12/20").orElseThrow().maximum());
        assertEquals(12, WarAcademyBadgeParser.parse("1220").orElseThrow().current());
        assertEquals(15, WarAcademyBadgeParser.parse("0/15").orElseThrow().maximum());
        assertTrue(WarAcademyBadgeParser.parse("0/4").isEmpty());
    }
}
