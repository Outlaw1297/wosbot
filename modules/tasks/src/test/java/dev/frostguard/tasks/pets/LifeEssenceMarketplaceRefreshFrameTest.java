package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Live Life Essence weekly-scroll miss from 2026-12-18 05:07 UTC. The week's free scroll
 * was already claimed and the Marketplace showed "Refreshes In: 2d 18:52:26" under the new
 * Life Essence Shop / Mark of Revival Shop sub-tab row. The old OCR band read that sub-tab
 * label instead, so the run was logged as an unknown outcome and retried every few minutes.
 * At 20:00 UTC the same day the Marketplace reopened on the Mark of Revival Shop, which has
 * neither the banner nor the free scroll, so the routine has to select its sub-tab first.
 */
class LifeEssenceMarketplaceRefreshFrameTest {

    private static final String FRAME = "/island/marketplace-life-essence-shop-claimed-week-20261218.png";
    private static final String REVIVAL_FRAME = "/island/marketplace-mark-of-revival-shop-20261218.png";
    /** TemplateSearchHelper's default threshold, used by the routine's free-scroll search. */
    private static final double FREE_SCROLL_THRESHOLD = 90;

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void refreshBandReadsTheWeeklyBannerBelowTheSubShopTabs() throws IOException, OcrException {
        String text = OcrEngine.recognizeText(rgbaFrame(bytes(FRAME)),
                LifeEssenceRoutine.MARKETPLACE_REFRESH_AREA.topLeft(),
                LifeEssenceRoutine.MARKETPLACE_REFRESH_AREA.bottomRight(),
                CommonOCRSettings.MARKETPLACE_REFRESH_SETTINGS).trim();

        assertTrue(LifeEssenceRoutine.marketplaceShowsWeeklyRefresh(text), () -> "read '" + text + "'");
    }

    @Test
    void claimedWeekShowsNoFreeScrollTile() throws IOException {
        ImageSearchResultData free = OpenCvPatternLocator.locatePattern(bytes(FRAME),
                TemplatesEnum.ISLAND_WEEKLY_FREE_SCROLL,
                new PointData(0, 0), new PointData(720, 1280), FREE_SCROLL_THRESHOLD);

        assertFalse(free.isFound(), () -> "unexpected Free tile, score=" + free.getMatchScore());
    }

    @Test
    void lifeEssenceShopSubTabIsSelectedOnTheClaimedWeekFrame() throws IOException {
        BufferedImage frame = image(FRAME);

        assertEquals(36 * 36, LifeEssenceMarketplace.selectedPixels(frame));
        assertTrue(LifeEssenceMarketplace.lifeEssenceShopSelected(frame));
    }

    @Test
    void markOfRevivalShopIsNotTakenForTheLifeEssenceShop() throws IOException {
        BufferedImage frame = image(REVIVAL_FRAME);

        assertEquals(0, LifeEssenceMarketplace.selectedPixels(frame));
        assertFalse(LifeEssenceMarketplace.lifeEssenceShopSelected(frame));
    }

    @Test
    void markOfRevivalShopHasNoWeeklyBannerToMistakeForAClaimedWeek() throws IOException, OcrException {
        String text = OcrEngine.recognizeText(rgbaFrame(bytes(REVIVAL_FRAME)),
                LifeEssenceRoutine.MARKETPLACE_REFRESH_AREA.topLeft(),
                LifeEssenceRoutine.MARKETPLACE_REFRESH_AREA.bottomRight(),
                CommonOCRSettings.MARKETPLACE_REFRESH_SETTINGS).trim();

        assertFalse(LifeEssenceRoutine.marketplaceShowsWeeklyRefresh(text), () -> "read '" + text + "'");
    }

    @Test
    void markOfRevivalTreasureMapsDoNotMatchTheFreeScrollTile() throws IOException {
        ImageSearchResultData free = OpenCvPatternLocator.locatePattern(bytes(REVIVAL_FRAME),
                TemplatesEnum.ISLAND_WEEKLY_FREE_SCROLL,
                new PointData(0, 0), new PointData(720, 1280), FREE_SCROLL_THRESHOLD);

        assertFalse(free.isFound(), () -> "paid map matched the Free tile, score=" + free.getMatchScore());
    }

    @Test
    void claimedWeekSchedulesTheMondayResetTheBannerCountsDownTo() {
        ZonedDateTime capturedAt = ZonedDateTime.of(2026, 12, 18, 5, 7, 35, 0, ZoneOffset.UTC);
        LocalDateTime bannerReset = capturedAt.plusDays(2).plusHours(18).plusMinutes(52).plusSeconds(26)
                .toLocalDateTime();

        LocalDateTime next = LifeEssenceRoutine.nextMondayReset(capturedAt);

        assertEquals(LocalDateTime.of(2026, 12, 21, 0, 0), next);
        assertTrue(Math.abs(Duration.between(next, bannerReset).toSeconds()) <= 60,
                () -> "next=" + next + " banner=" + bannerReset);
    }

    private static BufferedImage image(String path) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(bytes(path)));
    }

    private static RawImageData rgbaFrame(byte[] png) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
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

    private static byte[] bytes(String path) throws IOException {
        try (InputStream stream = LifeEssenceMarketplaceRefreshFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, path).readAllBytes();
        }
    }
}
