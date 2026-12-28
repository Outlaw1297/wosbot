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
import dev.frostguard.tasks.pets.LifeEssenceMarketplace.Layout;
import dev.frostguard.vision.match.OpenCvPatternLocator;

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
    void refreshBandReadsTheWeeklyBannerBelowTheSubShopTabs() throws IOException {
        assertBanner(FRAME, Layout.LIFE_ESSENCE_SHOP, "2026-12-18T05:07:35Z");
        assertBanner("/island/marketplace-life-essence-shop-five-days-20261215.png",
                Layout.LIFE_ESSENCE_SHOP, "2026-12-15T02:46:49Z");
        assertBanner("/island/marketplace-life-essence-shop-final-day-20261220.png",
                Layout.LIFE_ESSENCE_SHOP, "2026-12-20T20:24:54Z");
    }

    @Test
    void marketplaceWithoutSubTabsIsReadAsASingleShop() throws IOException {
        assertBanner("/island/marketplace-single-shop-final-day-20261227.png",
                Layout.SINGLE_SHOP, "2026-12-27T21:46:45Z");
        assertBanner("/island/marketplace-single-shop-one-day-20261226.png",
                Layout.SINGLE_SHOP, "2026-12-26T20:21:14Z");
    }

    private static void assertBanner(String path, Layout expected, String capturedAt) throws IOException {
        Layout layout = LifeEssenceMarketplace.layout(image(path));
        assertEquals(expected, layout, path);

        LifeEssenceMarketplace.RefreshBanner banner =
                LifeEssenceMarketplace.readRefreshBanner(rgbaFrame(bytes(path)), layout);
        ZonedDateTime now = ZonedDateTime.parse(capturedAt);
        assertTrue(banner.countsToWeeklyReset(now), () -> path + " read " + banner);
        assertFalse(banner.countsToWeeklyReset(now.plusHours(2)), () -> path + " accepted a stale countdown");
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
        assertEquals(Layout.OTHER_SUB_TAB, LifeEssenceMarketplace.layout(frame));
    }

    @Test
    void snowyWorldViewIsNotTakenForTheSelectedSubTab() throws IOException {
        BufferedImage frame = image("/island/marketplace-not-open-world-20261215.png");

        assertTrue(LifeEssenceMarketplace.lifeEssenceShopSelected(frame));
        assertEquals(Layout.UNKNOWN, LifeEssenceMarketplace.layout(frame));
    }

    @Test
    void markOfRevivalShopHasNoWeeklyBannerToMistakeForAClaimedWeek() throws IOException {
        ZonedDateTime now = ZonedDateTime.parse("2026-12-18T20:00:00Z");
        for (Layout layout : Layout.values()) {
            LifeEssenceMarketplace.RefreshBanner banner =
                    LifeEssenceMarketplace.readRefreshBanner(rgbaFrame(bytes(REVIVAL_FRAME)), layout);
            assertFalse(banner.countsToWeeklyReset(now), () -> layout + " read " + banner);
        }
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
