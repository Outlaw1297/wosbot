package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class ArenaExpeditionStartupRecoveryTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void classifiesArenaAndDefensiveHeaders() {
        assertEquals(
                ArenaExpeditionStartupRecovery.Screen.ARENA_OF_EXPEDITION,
                ArenaExpeditionStartupRecovery.classifyHeader("Arena of Expedition"));
        assertEquals(
                ArenaExpeditionStartupRecovery.Screen.DEFENSIVE_FORMATION,
                ArenaExpeditionStartupRecovery.classifyHeader("Defensive Formation Setup"));
        assertEquals(
                ArenaExpeditionStartupRecovery.Screen.NONE,
                ArenaExpeditionStartupRecovery.classifyHeader("Exploration"));
        assertEquals(
                ArenaExpeditionStartupRecovery.Screen.NONE,
                ArenaExpeditionStartupRecovery.classifyHeader("Arena"));
    }

    @Test
    void acceptsSaveLabelVariants() {
        assertTrue(ArenaExpeditionStartupRecovery.looksLikeSaveLabel("Save"));
        assertTrue(ArenaExpeditionStartupRecovery.looksLikeSaveLabel("SAVE"));
        assertFalse(ArenaExpeditionStartupRecovery.looksLikeSaveLabel("Equalize"));
        assertFalse(ArenaExpeditionStartupRecovery.looksLikeSaveLabel(null));
    }

    @Test
    void prefersSkipThenDefLineupThenSaveThenBack() {
        ArenaExpeditionStartupRecovery.OverlayEvidence skipOnly =
                new ArenaExpeditionStartupRecovery.OverlayEvidence(
                        foundStub(), missStub(), missStub());
        assertEquals(
                ArenaExpeditionStartupRecovery.NextAction.TAP_SKIP,
                ArenaExpeditionStartupRecovery.decideNextAction(
                        ArenaExpeditionStartupRecovery.Screen.ARENA_OF_EXPEDITION,
                        skipOnly,
                        false));

        ArenaExpeditionStartupRecovery.OverlayEvidence handOnly =
                new ArenaExpeditionStartupRecovery.OverlayEvidence(
                        missStub(), foundStub(), missStub());
        assertEquals(
                ArenaExpeditionStartupRecovery.NextAction.TAP_DEF_LINEUP,
                ArenaExpeditionStartupRecovery.decideNextAction(
                        ArenaExpeditionStartupRecovery.Screen.ARENA_OF_EXPEDITION,
                        handOnly,
                        false));

        assertEquals(
                ArenaExpeditionStartupRecovery.NextAction.TAP_BACK,
                ArenaExpeditionStartupRecovery.decideNextAction(
                        ArenaExpeditionStartupRecovery.Screen.ARENA_OF_EXPEDITION,
                        new ArenaExpeditionStartupRecovery.OverlayEvidence(
                                missStub(), missStub(), missStub()),
                        false));

        assertEquals(
                ArenaExpeditionStartupRecovery.NextAction.TAP_SAVE,
                ArenaExpeditionStartupRecovery.decideNextAction(
                        ArenaExpeditionStartupRecovery.Screen.DEFENSIVE_FORMATION,
                        new ArenaExpeditionStartupRecovery.OverlayEvidence(
                                missStub(), missStub(), missStub()),
                        false));
        assertEquals(
                ArenaExpeditionStartupRecovery.NextAction.TAP_BACK,
                ArenaExpeditionStartupRecovery.decideNextAction(
                        ArenaExpeditionStartupRecovery.Screen.DEFENSIVE_FORMATION,
                        new ArenaExpeditionStartupRecovery.OverlayEvidence(
                                missStub(), missStub(), missStub()),
                        true));
    }

    @Test
    void detectsTutorialHandOnDefLineupBlockedFrame() throws IOException {
        ArenaExpeditionStartupRecovery.OverlayEvidence evidence =
                ArenaExpeditionStartupRecovery.inspectOverlays(
                        bytes("/startup/arena-expedition-def-lineup-hand-20261214.png"));

        assertTrue(
                evidence.hand().isFound() || evidence.handMirror().isFound(),
                "hand=" + evidence.hand().getMatchScore()
                        + " mirror=" + evidence.handMirror().getMatchScore());
        assertFalse(evidence.skip().isFound(), "Skip must not fire on the finger step");
        assertEquals(
                ArenaExpeditionStartupRecovery.NextAction.TAP_DEF_LINEUP,
                ArenaExpeditionStartupRecovery.decideNextAction(
                        ArenaExpeditionStartupRecovery.Screen.ARENA_OF_EXPEDITION,
                        evidence,
                        false));
        PointData target = ArenaExpeditionStartupRecovery.handTapTarget(evidence);
        assertNotNull(target);
        assertTrue(target.getX() >= 520 && target.getX() <= 700,
                "hand tap x should land near Def. Lineup, got " + target.getX());
        assertTrue(target.getY() >= 1120 && target.getY() <= 1270,
                "hand tap y should land near Def. Lineup, got " + target.getY());
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream stream = ArenaExpeditionStartupRecoveryTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, path).readAllBytes();
        }
    }

    private static dev.frostguard.api.domain.ImageSearchResultData foundStub() {
        return dev.frostguard.api.domain.ImageSearchResultData.hit(100, 100, 90.0, 40, 40);
    }

    private static dev.frostguard.api.domain.ImageSearchResultData missStub() {
        return dev.frostguard.api.domain.ImageSearchResultData.miss();
    }
}
