package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ScoutTargetTest {

    @Test
    void readsPlainAndGameStyleCoordinates() {
        ScoutTarget.Parsed parsed = ScoutTarget.parse("512,640 First City\nX:498 Y:655\n\n 530 ; 661 ; Third, City ");

        assertEquals(List.of(new ScoutTarget(512, 640, "First City"), new ScoutTarget(498, 655, ""),
                new ScoutTarget(530, 661, "Third, City")), parsed.targets());
        assertTrue(parsed.rejectedLines().isEmpty());
    }

    @Test
    void keepsTheFirstNameOfARepeatedPosition() {
        assertEquals(List.of(new ScoutTarget(512, 640, "First")),
                ScoutTarget.parse("512,640 First\n512,640 Second").targets());
    }

    @Test
    void reportsLinesItCannotUseInsteadOfGuessing() {
        ScoutTarget.Parsed parsed = ScoutTarget.parse("First City\n512\n1200,5 Off the map\n12345,640\n512,640");

        assertEquals(List.of(new ScoutTarget(512, 640, "")), parsed.targets());
        assertEquals(List.of("First City", "512", "1200,5 Off the map", "12345,640"), parsed.rejectedLines());
    }

    @Test
    void readsNothingFromAnEmptySetting() {
        assertTrue(ScoutTarget.parse(null).targets().isEmpty());
        assertTrue(ScoutTarget.parse("  \n ").rejectedLines().isEmpty());
    }
}
