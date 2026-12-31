package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.alliance.AllianceScoutVisit.Card;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Confirmed;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Window;

class ScoutScreenTest {

    private static ScoutScreen screen(String name) {
        return new ScoutScreen(ScoutFrames.frame(name), ScoutFrames::text);
    }

    private static ScoutTarget at(int x, int y) {
        return new ScoutTarget(x, y, "");
    }

    @Test
    void offersAScoutOnlyForTheRightPositionAndAlliance() {
        ScoutScreen card = screen("card-other-alliance");

        assertEquals(Card.SCOUT_READY, card.card(at(693, 364), "TMS"));
        assertEquals(Card.OTHER_ALLIANCE, card.card(at(693, 364), "ABC"));
        assertEquals(Card.OTHER_POSITION, card.card(at(693, 365), "TMS"));
        assertFalse(card.isMap());
        assertFalse(card.isUnderThreat());
    }

    @Test
    void neverTakesAttackForScout() {
        assertTrue(screen("card-attack-in-scout-place").scoutButton().isEmpty());
        assertEquals(1118, screen("card-other-alliance").scoutButton().orElseThrow().topLeft().getY() + 15);
    }

    @Test
    void findsScoutOneRowLower() {
        BufferedImage card = ScoutFrames.image("card-other-alliance");
        card.setRGB(160, 1075, 405, 135, card.getRGB(160, 1015, 405, 135, null, 0, 405), 0, 405);

        ScoutScreen shifted = new ScoutScreen(ScoutFrames.frame(card), ScoutFrames::text);

        assertEquals(1178, shifted.scoutButton().orElseThrow().topLeft().getY() + 15);
    }

    @Test
    void readsTheScoutWindow() {
        ScoutScreen window = screen("scout-window");

        assertEquals(Window.SCOUT, window.window(at(697, 469)));
        assertEquals(Window.CLOSED, window.window(at(697, 468)));
        assertEquals(28_000, window.meatPrice());
        assertEquals(Confirmed.UNKNOWN, window.confirmed());
    }

    @Test
    void rejectsAPriceWithoutTheMeatIcon() {
        BufferedImage window = ScoutFrames.image("scout-window");
        for (int y = 530; y < 582; y++) {
            for (int x = 360; x < 400; x++) {
                window.setRGB(x, y, 0x3A8DFF);
            }
        }

        assertEquals(-1, new ScoutScreen(ScoutFrames.frame(window), ScoutFrames::text).meatPrice());
    }

    @Test
    void recognizesAShieldedCity() {
        assertEquals(Window.SHIELDED, screen("shield-message").window(at(540, 650)));
        assertEquals(-1, screen("shield-message").meatPrice());
    }

    @Test
    void seesThatEveryMarchSlotIsBusy() {
        ScoutScreen map = screen("map-all-slots-busy");

        assertFalse(map.hasFreeSlot());
        assertTrue(map.isMapAt(at(448, 716)));
        assertFalse(map.isMapAt(at(448, 717)));
        assertEquals(Confirmed.MAP, map.confirmed());
        assertFalse(map.isUnderThreat());
        assertTrue(screen("shield-message").hasFreeSlot());
    }

    @Test
    void seesTheRedEdgesOfAnApproachingMarch() {
        assertTrue(screen("screen-edges-under-threat").isUnderThreat());
    }

    @Test
    void comparesTagsWithTheirCapitalLetters() {
        assertTrue(ScoutScreen.hasTag("[TMS]TroubleMakers", "TMS"));
        assertTrue(ScoutScreen.hasTag("[ABC/Alliance", "ABC"));
        assertFalse(ScoutScreen.hasTag("[ABC]Alliance", "abc"));
        assertFalse(ScoutScreen.hasTag("", "ABC"));
    }
}
