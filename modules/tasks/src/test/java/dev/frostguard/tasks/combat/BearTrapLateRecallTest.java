package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Objects;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.tasks.combat.BearTrapLateRecall.Look;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class BearTrapLateRecallTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 30, 2, 3);
    private static final Look MOVING = new Look(0, false);
    private static final Look HOME = new Look(0, true);

    private final BearTrapLateRecall recall = new BearTrapLateRecall();

    @Test
    void theOwnRallyWaitsUntilRecalledTroopsAreHome() {
        recall.started(new Look(3, false), NOW);
        assertTrue(recall.holdsOwnRally());

        assertFalse(recall.follow(NOW.plusSeconds(5), () -> HOME), "too early to look again");
        assertTrue(recall.follow(NOW.plus(BearTrapLateRecall.CHECK_EVERY), () -> MOVING));
        assertTrue(recall.holdsOwnRally());

        assertTrue(recall.follow(NOW.plus(BearTrapLateRecall.CHECK_EVERY.multipliedBy(2)), () -> HOME));
        assertFalse(recall.holdsOwnRally());
        assertFalse(recall.follow(NOW.plusMinutes(5), () -> HOME));
    }

    @Test
    void theWaitAndTheChecksAreBounded() {
        recall.started(new Look(1, false), NOW);
        recall.follow(NOW.plus(BearTrapLateRecall.LONGEST_WAIT).minusSeconds(1), () -> MOVING);
        assertTrue(recall.holdsOwnRally());
        recall.follow(NOW.plus(BearTrapLateRecall.LONGEST_WAIT), () -> MOVING);
        assertFalse(recall.holdsOwnRally());

        int looks = 1;
        for (int minute = 3; minute < 30; minute++) {
            looks += recall.follow(NOW.plusMinutes(minute), () -> MOVING) ? 1 : 0;
        }
        assertEquals(BearTrapLateRecall.MAX_CHECKS, looks);
    }

    @Test
    void ralliesAlreadyOutDoNotDelayTheOwnRally() {
        recall.started(MOVING, NOW);
        assertFalse(recall.holdsOwnRally());

        recall.follow(NOW.plus(BearTrapLateRecall.CHECK_EVERY), () -> new Look(1, false));
        assertTrue(recall.holdsOwnRally(), "a march that reached its node was recalled");
    }

    @Test
    void joiningLeavesTheLastFreeMarchForTheOwnRally() {
        assertTrue(recall.mayJoin(true, () -> 0));
        recall.started(new Look(2, false), NOW);
        assertTrue(recall.mayJoin(true, () -> 2));
        assertFalse(recall.mayJoin(true, () -> 1));
        assertTrue(recall.mayJoin(false, () -> 1));
    }

    /** Rows on 2026-12-29: three returning, two gathering, one rallying. */
    @Test
    void onlyGatheringMarchesOfferARecall() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
        byte[] frame;
        try (InputStream stream = getClass().getResourceAsStream(
                "/events/bearhunt/marches-gather-and-rally-20261229.png")) {
            frame = Objects.requireNonNull(stream).readAllBytes();
        }
        assertFalse(recallIn(frame, 260, 445));
        assertTrue(recallIn(frame, 445, 565));
        assertFalse(recallIn(frame, 565, 640));
    }

    private static boolean recallIn(byte[] frame, int top, int bottom) {
        return OpenCvPatternLocator.locatePattern(frame, TemplatesEnum.MARCHES_AREA_RECALL_BUTTON,
                new PointData(0, top), new PointData(720, bottom), 90).isFound();
    }
}
