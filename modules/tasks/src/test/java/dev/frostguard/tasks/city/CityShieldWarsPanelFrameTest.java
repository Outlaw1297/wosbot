package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.CityShieldDurationEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;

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

        assertTrue(CityShieldWarsPanel.chooseUse(
                false, CityShieldDurationEnum.HOURS_8, frame).isEmpty(),
                "paid Use must be chosen from the duration title, not a fixed row Y");
    }

    @Test
    void catalogRowsFollowVisibleUsePillsAndTitleTemplates() throws IOException {
        BufferedImage image = load("/city/city-bonus-shield-catalog-20261207.png");
        List<CityShieldWarsPanel.CatalogRow> rows = CityShieldWarsPanel.catalogRows(image);
        assertEquals(5, rows.size(), rows.toString());
        CityShieldWarsPanel.CatalogRow twentyFour = CityShieldWarsPanel.rowForDuration(
                image, rows, CityShieldDurationEnum.HOURS_24).orElseThrow();
        assertTrue(Math.abs(twentyFour.midY() - 994) <= 8, "24h midY=" + twentyFour.midY());
        CityShieldWarsPanel.UseTarget paid = CityShieldWarsPanel.paidTarget(
                CityShieldDurationEnum.HOURS_24, twentyFour, image).orElseThrow();
        assertTrue(paid.enabled());
        assertEquals(CityShieldDurationEnum.HOURS_24, paid.duration());

        CityShieldWarsPanel.CatalogRow twoHour = CityShieldWarsPanel.rowForDuration(
                image, rows, CityShieldDurationEnum.HOURS_2).orElseThrow();
        assertTrue(Math.abs(twoHour.midY() - 548) <= 8, "2h midY=" + twoHour.midY());
        CityShieldWarsPanel.CatalogRow twelveHour = CityShieldWarsPanel.rowForDuration(
                image, rows, CityShieldDurationEnum.HOURS_12).orElseThrow();
        assertTrue(Math.abs(twelveHour.midY() - 845) <= 8, "12h midY=" + twelveHour.midY());
        assertTrue(twentyFour.midY() > twelveHour.midY());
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
        assertEquals(CityShieldDurationEnum.HOURS_24,
                CityShieldWarsPanel.durationFromObtainTitle("24h Shield").orElseThrow());
        assertTrue(CityShieldWarsPanel.durationFromObtainTitle("4h Shield").isEmpty());
        assertFalse(CityShieldWarsPanel.remainingMatchesDuration(Duration.ofHours(12),
                CityShieldDurationEnum.HOURS_24));
        assertTrue(CityShieldWarsPanel.remainingMatchesDuration(Duration.ofHours(24).minusMinutes(2),
                CityShieldDurationEnum.HOURS_24));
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
        int midX = (orange.origin().getX() + orange.extent().getX()) / 2;
        assertTrue(midX > 500, "Buy & Use must stay on the orange button, midX=" + midX);
    }

    @Test
    void liveObtainMoreTwelveHourFrameKeepsBuyAndUseOnTheButton() throws Exception {
        BufferedImage image = load("/city/city-shield-obtain-more-12h-20270101.png");
        RawImageData frame = raw(image);

        var orange = CityShieldWarsPanel.findGemSpendButton(
                image, CommonGameAreas.CITY_SHIELD_BUY_DIALOG_SEARCH).orElseThrow();
        int midX = (orange.origin().getX() + orange.extent().getX()) / 2;
        int midY = (orange.origin().getY() + orange.extent().getY()) / 2;
        assertTrue(midX > 520, "live Buy & Use midX=" + midX);
        assertTrue(midY > 350 && midY < 430, "live Buy & Use midY=" + midY);
        assertTrue(orange.origin().getX() >= 470, "unioned icon+button would start near x=90, got "
                + orange.origin().getX());

        String header = ocr(frame, CommonGameAreas.CITY_SHIELD_DIALOG_TITLE_OCR,
                CommonOCRSettings.CITY_SHIELD_DIALOG_TITLE_SETTINGS);
        assertTrue(CityShieldWarsPanel.mentionsObtainMore(header), header);
        assertEquals(CityShieldDurationEnum.HOURS_12,
                CityShieldWarsPanel.matchObtainDuration(image).orElseThrow());
        assertEquals(
                CityShieldWarsPanel.BuyDialog.OBTAIN_MORE,
                CityShieldWarsPanel.classifyBuyDialog(image, header));
        assertEquals(
                CityShieldWarsPanel.BuyDialog.OBTAIN_MORE,
                CityShieldWarsPanel.classifyBuyDialog(image, "Obtain more spend"));
    }

    @Test
    void liveObtainMoreTwentyFourHourFrameKeepsConfiguredDuration() throws Exception {
        BufferedImage image = load("/city/city-shield-obtain-more-24h-20270101.png");
        RawImageData frame = raw(image);

        var orange = CityShieldWarsPanel.findGemSpendButton(
                image, CommonGameAreas.CITY_SHIELD_BUY_DIALOG_SEARCH).orElseThrow();
        int midX = (orange.origin().getX() + orange.extent().getX()) / 2;
        int midY = (orange.origin().getY() + orange.extent().getY()) / 2;
        assertTrue(midX > 520, "live 24h Buy & Use midX=" + midX);
        assertTrue(midY > 350 && midY < 430, "live 24h Buy & Use midY=" + midY);

        String header = ocr(frame, CommonGameAreas.CITY_SHIELD_DIALOG_TITLE_OCR,
                CommonOCRSettings.CITY_SHIELD_DIALOG_TITLE_SETTINGS);
        String item = ocr(frame, CommonGameAreas.CITY_SHIELD_OBTAIN_ITEM_OCR,
                CommonOCRSettings.CITY_SHIELD_OBTAIN_ITEM_SETTINGS);
        assertTrue(CityShieldWarsPanel.mentionsObtainMore(header), header);
        assertEquals(CityShieldDurationEnum.HOURS_24,
                CityShieldWarsPanel.durationFromObtainTitle(item).orElseThrow(), item);
        assertEquals(CityShieldDurationEnum.HOURS_24,
                CityShieldWarsPanel.matchObtainDuration(image).orElseThrow());
        assertEquals(
                CityShieldWarsPanel.BuyDialog.OBTAIN_MORE,
                CityShieldWarsPanel.classifyBuyDialog(image, header + " spend"));
        assertTrue(CityShieldWarsPanel.durationFromObtainTitle("4h Shield").isEmpty(),
                "dropped leading digit must not count as 24h");
        assertEquals(CityShieldDurationEnum.HOURS_24,
                CityShieldWarsPanel.durationFromObtainTitle("24h Shield").orElseThrow());
        assertEquals(CityShieldDurationEnum.HOURS_12,
                CityShieldWarsPanel.durationFromObtainTitle("12h Shield").orElseThrow());
    }

    @Test
    void leftoverStaminaObtainMoreIsRecognizedBeforeCityBonus() throws Exception {
        BufferedImage image = load("/city/city-shield-stamina-obtain-more-20270101.png");
        String header = ocr(raw(image), CommonGameAreas.CITY_SHIELD_DIALOG_TITLE_OCR,
                CommonOCRSettings.CITY_SHIELD_DIALOG_TITLE_SETTINGS);
        assertTrue(CityShieldWarsPanel.mentionsObtainMore(header), header);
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
        assertEquals(
                CityShieldWarsPanel.BuyDialog.REPLACE_CONFIRM,
                CityShieldWarsPanel.classifyBuyDialog(frame, "Confirmation"));
    }

    @Test
    void replaceConfirmFrameFindsBlueConfirmAndReadsRemaining() throws Exception {
        BufferedImage image = load("/city/city-shield-replace-confirm-20270101.png");
        RawImageData frame = raw(image);

        var confirm = CityShieldWarsPanel.findReplaceConfirmButton(image).orElseThrow();
        int midX = (confirm.origin().getX() + confirm.extent().getX()) / 2;
        int midY = (confirm.origin().getY() + confirm.extent().getY()) / 2;
        assertTrue(midX >= 480 && midX <= 560, "Confirm midX=" + midX);
        assertTrue(midY >= 830 && midY <= 880, "Confirm midY=" + midY);

        var cancel = CityShieldWarsPanel.findGemSpendButton(
                image, CommonGameAreas.CITY_SHIELD_BUY_DIALOG_SEARCH).orElseThrow();
        int cancelMidX = (cancel.origin().getX() + cancel.extent().getX()) / 2;
        assertTrue(cancelMidX < 300, "Cancel is the left orange control, midX=" + cancelMidX);

        String title = ocr(frame, CommonGameAreas.CITY_SHIELD_PURCHASE_TITLE_OCR,
                CommonOCRSettings.CITY_SHIELD_DIALOG_TITLE_SETTINGS);
        String remaining = ocr(frame, CommonGameAreas.CITY_SHIELD_REPLACE_TIMER_OCR,
                CommonOCRSettings.CITY_SHIELD_TIMER_SETTINGS);
        assertTrue(title.toLowerCase().contains("confirmation"), title);
        assertEquals(
                CityShieldWarsPanel.BuyDialog.REPLACE_CONFIRM,
                CityShieldWarsPanel.classifyBuyDialog(image, title));
        assertEquals(
                CityShieldWarsPanel.BuyDialog.REPLACE_CONFIRM,
                CityShieldWarsPanel.classifyBuyDialog(image, ""));
        Duration parsed = CityShieldWarsPanel.parseTimer(remaining);
        assertTrue(parsed != null && parsed.toHours() >= 20 && parsed.toHours() <= 21, remaining);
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

    private static RawImageData raw(BufferedImage image) {
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) ((rgb >> 16) & 0xFF);
                rgba[offset++] = (byte) ((rgb >> 8) & 0xFF);
                rgba[offset++] = (byte) (rgb & 0xFF);
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }

    private static String ocr(RawImageData frame, dev.frostguard.api.domain.AreaData area,
            dev.frostguard.api.domain.OcrSettingsData settings) throws Exception {
        String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
        return text == null ? "" : text.trim();
    }

    private static byte[] resourceBytes(String path) throws IOException {
        try (InputStream in = CityShieldWarsPanelFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(in, path).readAllBytes();
        }
    }
}
