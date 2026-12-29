package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.tasks.dailies.IntelligenceRoutine.ExecuteAllState;
import dev.frostguard.tasks.dailies.IntelligenceRoutine.IntelDispatch;

class IntelClaimButtonTest {

    private static final Color CLAIM_GREEN = new Color(38, 183, 87);
    private static final Color EXECUTE_BLUE = new Color(77, 162, 255);
    private static final Color DISABLED_GREY = new Color(120, 125, 135);

    @Test
    void findsTheWideButtonOfAccountsWithoutExecuteAll() throws IOException {
        BufferedImage frame = frame("intel-wide-claim-all-20261229.png");

        assertEquals(Optional.of(CommonGameAreas.INTEL_CLAIM_WIDE_BUTTON_FILL), IntelClaimButton.activeFill(frame));
    }

    @Test
    void theWideButtonIsClaimedBeforeMarkersAreOpenedOneByOne() throws IOException {
        boolean claimActive = IntelClaimButton.activeFill(frame("intel-wide-claim-all-20261229.png")).isPresent();

        assertEquals(IntelDispatch.CLAIM,
                IntelligenceRoutine.chooseIntelDispatch(ExecuteAllState.EXHAUSTED, true, claimActive));
    }

    @Test
    void findsTheRightButtonBesideExecuteAll() {
        assertEquals(Optional.of(CommonGameAreas.INTEL_CLAIM_BUTTON_FILL),
                IntelClaimButton.activeFill(twoButtons(EXECUTE_BLUE, CLAIM_GREEN)));
        assertEquals(Optional.of(CommonGameAreas.INTEL_CLAIM_BUTTON_FILL),
                IntelClaimButton.activeFill(twoButtons(DISABLED_GREY, CLAIM_GREEN)));
    }

    @Test
    void greyButtonsHaveNothingToClaim() {
        assertTrue(IntelClaimButton.activeFill(twoButtons(EXECUTE_BLUE, DISABLED_GREY)).isEmpty());
        assertTrue(IntelClaimButton.activeFill(twoButtons(DISABLED_GREY, DISABLED_GREY)).isEmpty());

        BufferedImage wide = background();
        paint(wide, DISABLED_GREY, 200, 1160, 320, 85);
        assertTrue(IntelClaimButton.activeFill(wide).isEmpty());
    }

    @Test
    void neverTakesOtherScreensForTheWideButton() throws IOException {
        for (String name : new String[] {"intel-dual-buttons-20261104.png", "intel-rewards-overlay-20261207.png",
                "journey-victory-20260821.png"}) {
            assertTrue(IntelClaimButton.activeFill(frame(name)).isEmpty(), name);
        }
    }

    private static BufferedImage twoButtons(Color execute, Color claim) {
        BufferedImage frame = background();
        paint(frame, execute, 40, 1145, 310, 85);
        paint(frame, claim, 370, 1145, 310, 85);
        return frame;
    }

    private static BufferedImage background() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        paint(frame, new Color(95, 121, 158), 0, 0, 720, 1280);
        return frame;
    }

    private static void paint(BufferedImage frame, Color color, int x, int y, int width, int height) {
        Graphics2D graphics = frame.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(x, y, width, height);
        graphics.dispose();
    }

    private static BufferedImage frame(String name) throws IOException {
        try (InputStream stream = IntelClaimButtonTest.class.getResourceAsStream("/intel/" + name)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing test fixture: " + name));
        }
    }
}
