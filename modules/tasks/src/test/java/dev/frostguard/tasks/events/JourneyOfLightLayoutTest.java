package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class JourneyOfLightLayoutTest {

    @Test
    void queueTimerRequiresAFullHoursMinutesSecondsRead() {
        assertTrue(JourneyOfLightLayout.isQueueTimer("05:50:19"));
        assertTrue(JourneyOfLightLayout.isQueueTimer("7:19:36"));
        assertFalse(JourneyOfLightLayout.isQueueTimer(null));
        assertFalse(JourneyOfLightLayout.isQueueTimer(""));
        assertFalse(JourneyOfLightLayout.isQueueTimer("1"));
        assertFalse(JourneyOfLightLayout.isQueueTimer("11"));
        assertFalse(JourneyOfLightLayout.isQueueTimer(":20:01"));
        assertFalse(JourneyOfLightLayout.isQueueTimer("050419"));
        assertFalse(JourneyOfLightLayout.isQueueTimer("9:350:15"));
    }

    @Test
    void parsesEmployDialogGemCosts() {
        assertEquals(2000, JourneyOfLightLayout.parseEmployGemCost(
                "Spend 2000Gems to employ another expedition team?"));
        assertEquals(10000, JourneyOfLightLayout.parseEmployGemCost(
                "Spend 10,000 Gems to employ another expedition team?"));
        assertEquals(null, JourneyOfLightLayout.parseEmployGemCost("Employ Expedition Teams"));
    }

    @Test
    void classifiesEmployableClaimableAndTimedSlotLabels() {
        assertTrue(JourneyOfLightLayout.slotLooksEmployable("Employ Expedition Teams"));
        assertFalse(JourneyOfLightLayout.slotLooksEmployable("Finish"));
        assertTrue(JourneyOfLightLayout.slotLooksClaimable("Claim"));
        assertTrue(JourneyOfLightLayout.slotLooksClaimable("ernClaim"));
        assertFalse(JourneyOfLightLayout.slotLooksClaimable("Dispatch All"));
        assertTrue(JourneyOfLightLayout.slotLooksTimed("Finish 07:19:36"));
        assertFalse(JourneyOfLightLayout.slotLooksTimed("Employ Expedition Teams"));
    }

    @Test
    void detectsBlueAssembleOnCommonTreasuresFrame() throws IOException {
        BufferedImage frame = image("/events/journey-of-light-my-treasures-common-assemble-20261213.png");
        assertTrue(JourneyOfLightLayout.isAssembleEnabled(
                frame, JourneyOfLightLayout.TREASURE_ASSEMBLE_BUTTONS[0]));
    }

    @Test
    void detectsBlueAssembleOnPremiumTreasuresFrame() throws IOException {
        BufferedImage frame = image("/events/journey-of-light-my-treasures-premium-assemble-20261213.png");
        assertTrue(JourneyOfLightLayout.isAssembleEnabled(
                frame, JourneyOfLightLayout.TREASURE_ASSEMBLE_BUTTONS[1]));
        assertFalse(JourneyOfLightLayout.isAssembleEnabled(
                frame, JourneyOfLightLayout.TREASURE_ASSEMBLE_BUTTONS[0]));
    }

    @Test
    void detectsDispatchAllEnabledOnlyWhenBlue() throws IOException {
        assertTrue(JourneyOfLightLayout.isDispatchAllEnabled(
                image("/events/journey-of-light-queues-employ-available-20261213.png")));
        assertFalse(JourneyOfLightLayout.isDispatchAllEnabled(
                image("/events/journey-of-light-queues-running-20261213.png")));
        assertTrue(JourneyOfLightLayout.isDispatchAllEnabled(
                image("/events/journey-of-light-queues-dispatch-ready-20261214.png")));
        assertFalse(JourneyOfLightLayout.isDispatchAllEnabled(
                image("/events/journey-of-light-queues-claim-ready-20261214.png")));
    }

    @Test
    void detectsClaimAllEnabledOnlyWhenGreen() throws IOException {
        assertTrue(JourneyOfLightLayout.isClaimAllEnabled(
                image("/events/journey-of-light-queues-claim-ready-20261214.png")));
        assertFalse(JourneyOfLightLayout.isClaimAllEnabled(
                image("/events/journey-of-light-queues-dispatch-ready-20261214.png")));
        assertFalse(JourneyOfLightLayout.isClaimAllEnabled(
                image("/events/journey-of-light-queues-running-20261213.png")));
    }

    private static BufferedImage image(String resource) throws IOException {
        try (InputStream stream = JourneyOfLightLayoutTest.class.getResourceAsStream(resource)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing fixture " + resource));
        }
    }
}
