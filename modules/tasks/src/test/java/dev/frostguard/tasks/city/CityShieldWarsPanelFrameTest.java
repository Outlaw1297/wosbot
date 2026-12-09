package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.CityShieldDurationEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class CityShieldWarsPanelFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void activeWarsListShowsGreenShieldTimerBand() throws IOException {
        BufferedImage frame = load("/city/city-bonus-wars-active-20261207.png");
        CityShieldWarsPanel.ActiveTimer active = CityShieldWarsPanel.classifyActive(frame);

        assertEquals(CityShieldWarsPanel.Presence.ACTIVE, active.presence());
        assertTrue(active.greenPixels() >= CityShieldWarsPanel.ACTIVE_GREEN_MIN_PIXELS, String.valueOf(active.greenPixels()));
    }

    @Test
    void idleWarsListHasNoActiveGreenTimerBand() throws IOException {
        BufferedImage frame = load("/city/city-bonus-wars-idle-20261207.png");
        CityShieldWarsPanel.ActiveTimer idle = CityShieldWarsPanel.classifyActive(frame);

        assertEquals(CityShieldWarsPanel.Presence.IDLE, idle.presence());
    }

    @Test
    void parsesShieldTimerText() {
        assertEquals(Duration.ofSeconds(1 * 3600 + 59 * 60 + 55),
                CityShieldWarsPanel.parseTimer("01:59:55"));
        assertEquals(
                CityShieldWarsPanel.Presence.ACTIVE,
                CityShieldWarsPanel.withParsedTimer(
                        new CityShieldWarsPanel.ActiveTimer(CityShieldWarsPanel.Presence.ACTIVE, null, 1000),
                        "01:59:55").presence());
    }

    @Test
    void catalogUseTargetsPreferBlueEnabledRows() throws IOException {
        BufferedImage frame = load("/city/city-bonus-shield-catalog-20261207.png");

        CityShieldWarsPanel.UseTarget twoHour = CityShieldWarsPanel.useTarget(
                CityShieldDurationEnum.HOURS_2, frame).orElseThrow();
        assertTrue(twoHour.enabled());

        CityShieldWarsPanel.UseTarget eightHour = CityShieldWarsPanel.useTarget(
                CityShieldDurationEnum.HOURS_8, frame).orElseThrow();
        assertTrue(eightHour.enabled());
    }

    @Test
    void preferFreeSelectsRechargeableWhenChargeControlIsBlue() throws IOException {
        BufferedImage frame = load("/city/city-bonus-shield-catalog-20261207.png");

        CityShieldWarsPanel.UseTarget free = CityShieldWarsPanel.rechargeableTarget(frame).orElseThrow();
        assertTrue(free.rechargeable());
        assertTrue(free.enabled(), "Left N/M charge control should read as usable");

        CityShieldWarsPanel.UseTarget chosen = CityShieldWarsPanel.chooseUse(
                true, CityShieldDurationEnum.HOURS_8, frame).orElseThrow();
        assertTrue(chosen.rechargeable());

        CityShieldWarsPanel.UseTarget paid = CityShieldWarsPanel.chooseUse(
                false, CityShieldDurationEnum.HOURS_8, frame).orElseThrow();
        assertFalse(paid.rechargeable());
        assertEquals(CityShieldDurationEnum.HOURS_8, paid.duration());
    }

    @Test
    void shieldRowIconTemplateMatchesWarsList() throws IOException {
        byte[] bytes = resourceBytes("/city/city-bonus-wars-idle-20261207.png");
        ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(
                bytes,
                "/templates/shield/shieldRowIcon.png",
                new PointData(20, 170),
                new PointData(160, 320),
                0);
        assertTrue(hit.isFound(), "score=" + hit.getMatchScore());
        assertTrue(hit.getMatchScore() >= 80, String.valueOf(hit.getMatchScore()));
    }

    @Test
    void cityBonusTitleTemplateMatchesPanel() throws IOException {
        byte[] bytes = resourceBytes("/city/city-bonus-wars-active-20261207.png");
        ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(
                bytes,
                "/templates/shield/cityBonusTitle.png",
                new PointData(60, 10),
                new PointData(340, 90),
                0);
        assertTrue(hit.isFound(), "score=" + hit.getMatchScore());
    }

    @Test
    void catalogTitleHintsMatchDurationLabels() {
        assertTrue(CityShieldWarsPanel.catalogTitleMentions("2h Shield", CityShieldDurationEnum.HOURS_2));
        assertTrue(CityShieldWarsPanel.catalogTitleMentions("8h Shield Protects", CityShieldDurationEnum.HOURS_8));
        assertFalse(CityShieldWarsPanel.catalogTitleMentions("12h Shield", CityShieldDurationEnum.HOURS_2));
    }

    @Test
    void obtainMoreFrameFindsBuyAndUseOrangeCta() throws IOException {
        BufferedImage frame = load("/city/city-shield-obtain-more-20261208.png");

        var orange = CityShieldWarsPanel.findGemSpendButton(
                frame, CommonGameAreas.CITY_SHIELD_BUY_DIALOG_SEARCH).orElseThrow();
        int midY = (orange.origin().getY() + orange.extent().getY()) / 2;
        assertTrue(midY < 650, "Buy & Use should sit mid-dialog, midY=" + midY);

        assertEquals(
                CityShieldWarsPanel.BuyDialog.OBTAIN_MORE,
                CityShieldWarsPanel.classifyBuyDialog(frame, "Obtain more Owned: 0"));
        assertEquals(
                CityShieldWarsPanel.BuyDialog.OBTAIN_MORE,
                CityShieldWarsPanel.classifyBuyDialog(frame, ""));
        assertTrue(CityShieldWarsPanel.mentionsOwnedZero("Owned: 0"));
    }

    @Test
    void purchaseConfirmFrameFindsGemSpendOrangeCta() throws IOException {
        BufferedImage frame = load("/city/city-shield-purchase-confirm-20261208.png");

        var orange = CityShieldWarsPanel.findGemSpendButton(
                frame, CommonGameAreas.CITY_SHIELD_BUY_DIALOG_SEARCH).orElseThrow();
        int midY = (orange.origin().getY() + orange.extent().getY()) / 2;
        assertTrue(midY >= 650, "Purchase confirm should sit lower, midY=" + midY);

        assertEquals(
                CityShieldWarsPanel.BuyDialog.PURCHASE_CONFIRM,
                CityShieldWarsPanel.classifyBuyDialog(frame, "Purchase Confirm to spend"));
        assertEquals(
                CityShieldWarsPanel.BuyDialog.PURCHASE_CONFIRM,
                CityShieldWarsPanel.classifyBuyDialog(frame, ""));
    }

    @Test
    void warsListFramesAreNotBuyDialogs() throws IOException {
        BufferedImage active = load("/city/city-bonus-wars-active-20261207.png");
        BufferedImage idle = load("/city/city-bonus-wars-idle-20261207.png");
        BufferedImage catalog = load("/city/city-bonus-shield-catalog-20261207.png");

        assertEquals(CityShieldWarsPanel.BuyDialog.NONE,
                CityShieldWarsPanel.classifyBuyDialog(active, ""));
        assertEquals(CityShieldWarsPanel.BuyDialog.NONE,
                CityShieldWarsPanel.classifyBuyDialog(idle, ""));
        assertEquals(CityShieldWarsPanel.BuyDialog.NONE,
                CityShieldWarsPanel.classifyBuyDialog(catalog, ""));
    }

    private static BufferedImage load(String path) throws IOException {
        try (InputStream in = CityShieldWarsPanelFrameTest.class.getResourceAsStream(path)) {
            return ImageIO.read(Objects.requireNonNull(in, path));
        }
    }

    private static byte[] resourceBytes(String path) throws IOException {
        try (InputStream in = CityShieldWarsPanelFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(in, path).readAllBytes();
        }
    }
}
