package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.AllianceShopItemEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Live Alliance Shop frames, 720x1280. The 2026-12-16 frames have the expert
 * discount banner and nothing bought yet. The 2026-11-30 frame is a different
 * account without the banner, with Scene Fragments, Pet Food and Pet Chest
 * already sold out.
 * The scrolled Today frame shows the fourth card row that the nine-card grid
 * never reaches. The VIP frames show a sold-out 100 pack and, from a second
 * character with a 10% banner, a 10 pack on Week card 8.
 */
class AllianceShopCardFrameTest {

    private static final String WEEK = "/alliance/shop-week-expert-20261216.png";
    private static final String TODAY = "/alliance/shop-today-expert-20261216.png";
    private static final String TODAY_SCROLLED = "/alliance/shop-today-scrolled-expert-20261216.png";
    private static final String WEEK_SOLD_OUT = "/alliance/shop-week-soldout-20261130.png";
    private static final String TODAY_VIP_SOLD_OUT = "/alliance/shop-today-vip-soldout-20261216.png";
    private static final String WEEK_VIP_TEN = "/alliance/shop-week-vip10-other-character-20261216.png";
    private static final String WEEK_LOWERED = "/alliance/shop-week-lowered-grid-20261221.png";
    private static final String TODAY_SHORT_PRICE = "/alliance/shop-today-vip10-short-price-20261223.png";
    private static final String WEEK_TELEPORTS = "/alliance/shop-week-teleports-20261218.png";

    private static final List<TemplatesEnum> ITEM_TEMPLATES = List.of(
            TemplatesEnum.ALLIANCE_SHOP_SCENE_FRAGMENT,
            TemplatesEnum.ALLIANCE_SHOP_MYTHIC_HERO_SHARD,
            TemplatesEnum.ALLIANCE_SHOP_PET_FOOD,
            TemplatesEnum.ALLIANCE_SHOP_PET_CHEST,
            TemplatesEnum.ALLIANCE_SHOP_TRANSFER_PASS,
            TemplatesEnum.ALLIANCE_SHOP_VIP_XP,
            TemplatesEnum.ALLIANCE_SHOP_RECALL_MARCH,
            TemplatesEnum.ALLIANCE_SHOP_ADVANCED_TELEPORT,
            TemplatesEnum.ALLIANCE_SHOP_TERRITORY_TELEPORT);

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void weekTabFindsEachWeeklyItemOnItsOwnCardFirst() throws IOException {
        RawImageData frame = frame(WEEK);

        assertEquals(1, firstMatchingCard(frame, true, AllianceShopItemEnum.SCENE_FRAGMENTS,
                TemplatesEnum.ALLIANCE_SHOP_SCENE_FRAGMENT));
        assertEquals(2, firstMatchingCard(frame, true, AllianceShopItemEnum.MYTHIC_HERO_SHARDS,
                TemplatesEnum.ALLIANCE_SHOP_MYTHIC_HERO_SHARD));
        assertEquals(3, firstMatchingCard(frame, true, AllianceShopItemEnum.PET_FOOD,
                TemplatesEnum.ALLIANCE_SHOP_PET_FOOD));
        assertEquals(4, firstMatchingCard(frame, true, AllianceShopItemEnum.PET_CHEST,
                TemplatesEnum.ALLIANCE_SHOP_PET_CHEST));
        assertEquals(5, firstMatchingCard(frame, true, AllianceShopItemEnum.TRANSFER_PASS,
                TemplatesEnum.ALLIANCE_SHOP_TRANSFER_PASS));
    }

    @Test
    void soldOutCardsOnAnotherAccountWithoutTheBannerAreStillIdentified() throws IOException {
        RawImageData frame = frame(WEEK_SOLD_OUT);

        assertEquals(1, firstMatchingCard(frame, false, AllianceShopItemEnum.SCENE_FRAGMENTS,
                TemplatesEnum.ALLIANCE_SHOP_SCENE_FRAGMENT));
        assertEquals(2, firstMatchingCard(frame, false, AllianceShopItemEnum.MYTHIC_HERO_SHARDS,
                TemplatesEnum.ALLIANCE_SHOP_MYTHIC_HERO_SHARD));
        assertEquals(3, firstMatchingCard(frame, false, AllianceShopItemEnum.PET_FOOD,
                TemplatesEnum.ALLIANCE_SHOP_PET_FOOD));
        assertEquals(4, firstMatchingCard(frame, false, AllianceShopItemEnum.PET_CHEST,
                TemplatesEnum.ALLIANCE_SHOP_PET_CHEST));
        assertEquals(5, firstMatchingCard(frame, false, AllianceShopItemEnum.TRANSFER_PASS,
                TemplatesEnum.ALLIANCE_SHOP_TRANSFER_PASS));
    }

    @Test
    void noItemTemplateMatchesAnotherItemsCard() throws IOException {
        Map<TemplatesEnum, List<Integer>> week = Map.of(
                TemplatesEnum.ALLIANCE_SHOP_SCENE_FRAGMENT, List.of(1),
                TemplatesEnum.ALLIANCE_SHOP_MYTHIC_HERO_SHARD, List.of(2),
                TemplatesEnum.ALLIANCE_SHOP_PET_FOOD, List.of(3),
                TemplatesEnum.ALLIANCE_SHOP_PET_CHEST, List.of(4),
                TemplatesEnum.ALLIANCE_SHOP_TRANSFER_PASS, List.of(5));
        assertOnlyExpectedCardsMatch(frame(WEEK), true, week);
        assertOnlyExpectedCardsMatch(frame(WEEK_SOLD_OUT), false, week);
        assertOnlyExpectedCardsMatch(frame(TODAY), true,
                Map.of(TemplatesEnum.ALLIANCE_SHOP_VIP_XP, List.of(8)));
    }

    @Test
    void vipPackSizeComesFromItsLabelOnEveryPlatform() throws IOException {
        assertEquals(100, vipDenomination(frame(TODAY), 8));
        assertEquals(100, vipDenomination(frame(TODAY_VIP_SOLD_OUT), 8));
        assertEquals(10, vipDenomination(frame(WEEK_VIP_TEN), 8));
    }

    @Test
    void marchRecallAndTenVipPackSitBelowTheNineVisibleCards() throws IOException {
        RawImageData scrolled = frame(TODAY_SCROLLED);
        PointData listTop = new PointData(27, 300);
        PointData listBottom = new PointData(697, 1190);

        ImageSearchResultData recall = OpenCvPatternLocator.locatePatternMultiScale(scrolled,
                TemplatesEnum.ALLIANCE_SHOP_RECALL_MARCH.getTemplate(), listTop, listBottom,
                AllianceShopCardLocator.ITEM_ICON_THRESHOLD);
        assertTrue(recall.isFound());
        assertTrue(recall.getPoint().getY() > 950, "March Recall is on the fourth row: " + recall.getPoint());

        RawImageData unscrolled = frame(TODAY);
        for (int card = 1; card <= AllianceShopCardLocator.VISIBLE_CARDS; card++) {
            assertTrue(score(unscrolled, true, card, TemplatesEnum.ALLIANCE_SHOP_RECALL_MARCH)
                    < AllianceShopCardLocator.ITEM_ICON_THRESHOLD, "card " + card);
        }
    }

    @Test
    void readsEveryPriceOnTheReferenceShopFrames() throws IOException {
        assertPrices(frame(WEEK), true, 16_000, 91_660, 16_660, 25_000, 125_000, 15_070, 7_150, 18_150, 6_500);
        assertPrices(frame(TODAY), true, 31_350, 24_700, 3_250, 7_150, 24_700, 12_350, 14_300, 1_660, 6_500);
        assertPrices(frame(TODAY_VIP_SOLD_OUT), true,
                31_350, 24_700, 3_250, 7_150, 24_700, 12_350, 14_300, null, 6_500);
        assertPrices(frame(WEEK_VIP_TEN), true, null, 83_330, 13_330, 20_000, 100_000, 12_060, 65_000, 130, 5_200);
        assertPrices(frame(WEEK_SOLD_OUT), false, null, 100_000, null, null, 150_000, 18_000, 19_800, 7_800, 12_000);
    }

    @Test
    void readsRedPricesAndQuantitiesOnTheLoweredWeekGrid() throws IOException, OcrException {
        RawImageData frame = frame(WEEK_LOWERED);
        int shift = AllianceShopPriceReader.gridShift(frame, true);
        assertEquals(13, shift);

        AreaData card = AllianceShopCardLocator.shifted(AllianceShopCardLocator.itemArea(3, true), shift);
        assertTrue(AllianceShopPriceReader.locate(ImageConverter.toBufferedImage(frame), card).red());
        assertEquals(16_660, AllianceShopPriceReader.read(frame, card));

        AreaData quantity = AllianceShopCardLocator.cardArea(3, true, 65, 165 + shift, 100, 35);
        OcrSettingsData settings = OcrSettingsData.assembler()
                .charWhitelist("0123456789")
                .setTextColor(Color.white)
                .stripBackground(true)
                .build();
        assertEquals("15", OcrEngine.recognizeText(frame, quantity.topLeft(), quantity.bottomRight(), settings).trim());
    }

    @Test
    void readsAShortPriceWhoseCoinIconSitsFurtherRight() throws IOException {
        RawImageData frame = frame(TODAY_SHORT_PRICE);

        assertEquals(0, AllianceShopPriceReader.gridShift(frame, true));
        assertEquals(630, AllianceShopPriceReader.read(frame, AllianceShopCardLocator.itemArea(8, true)));
    }

    @Test
    void identifiesBothTeleportsFromLiveIcons() throws IOException {
        RawImageData frame = frame(WEEK_TELEPORTS);
        int shift = AllianceShopPriceReader.gridShift(frame, true);
        for (int card = 1; card <= AllianceShopCardLocator.VISIBLE_CARDS; card++) {
            AreaData area = AllianceShopCardLocator.shifted(AllianceShopCardLocator.itemArea(card, true), shift);
            assertEquals(card == 8, matches(frame, area, TemplatesEnum.ALLIANCE_SHOP_TERRITORY_TELEPORT), "card " + card);
            assertEquals(card == 9, matches(frame, area, TemplatesEnum.ALLIANCE_SHOP_ADVANCED_TELEPORT), "card " + card);
        }
        assertTrue(score(frame(WEEK_VIP_TEN), true, 7, TemplatesEnum.ALLIANCE_SHOP_ADVANCED_TELEPORT)
                >= AllianceShopCardLocator.ITEM_ICON_THRESHOLD);
    }

    private static boolean matches(RawImageData frame, AreaData area, TemplatesEnum template) {
        return OpenCvPatternLocator.locatePatternMultiScale(frame, template.getTemplate(),
                area.topLeft(), area.bottomRight(), AllianceShopCardLocator.ITEM_ICON_THRESHOLD).isFound();
    }

    private static void assertPrices(RawImageData frame, boolean expertUnlocked, Integer... prices) {
        for (int card = 1; card <= prices.length; card++) {
            assertEquals(prices[card - 1],
                    AllianceShopPriceReader.read(frame, AllianceShopCardLocator.itemArea(card, expertUnlocked)),
                    "card " + card);
        }
    }

    private static Integer vipDenomination(RawImageData frame, int card) {
        AreaData area = AllianceShopCardLocator.vipDenominationArea(card, true);
        boolean hundred = labelScore(frame, area, TemplatesEnum.ALLIANCE_SHOP_100_VIP_XP)
                >= AllianceShopCardLocator.VIP_LABEL_THRESHOLD;
        boolean ten = !hundred && labelScore(frame, area, TemplatesEnum.ALLIANCE_SHOP_10_VIP_XP)
                >= AllianceShopCardLocator.VIP_LABEL_THRESHOLD;
        return AllianceShopCardLocator.vipDenominationFromLabels(hundred, ten);
    }

    private static double labelScore(RawImageData frame, AreaData area, TemplatesEnum label) {
        return OpenCvPatternLocator.locatePattern(frame, label.getTemplate(),
                area.topLeft(), area.bottomRight(), 0).getMatchPercentage();
    }

    private static Integer firstMatchingCard(RawImageData frame, boolean expertUnlocked,
                                             AllianceShopItemEnum item, TemplatesEnum template) {
        Integer hint = AllianceShopCardLocator.preferredCardHint(item);
        for (int card : AllianceShopCardLocator.cardSearchOrder(hint, AllianceShopCardLocator.VISIBLE_CARDS)) {
            if (score(frame, expertUnlocked, card, template) >= AllianceShopCardLocator.ITEM_ICON_THRESHOLD) {
                assertEquals(hint, card, item + " hint should point at the card that holds it");
                return card;
            }
        }
        return null;
    }

    private static void assertOnlyExpectedCardsMatch(RawImageData frame, boolean expertUnlocked,
                                                     Map<TemplatesEnum, List<Integer>> expected) {
        for (TemplatesEnum template : ITEM_TEMPLATES) {
            List<Integer> matched = new ArrayList<>();
            for (int card = 1; card <= AllianceShopCardLocator.VISIBLE_CARDS; card++) {
                if (score(frame, expertUnlocked, card, template) >= AllianceShopCardLocator.ITEM_ICON_THRESHOLD) {
                    matched.add(card);
                }
            }
            assertEquals(expected.getOrDefault(template, List.of()), matched, template.name());
        }
    }

    private static double score(RawImageData frame, boolean expertUnlocked, int card, TemplatesEnum template) {
        AreaData area = AllianceShopCardLocator.itemArea(card, expertUnlocked);
        ImageSearchResultData result = OpenCvPatternLocator.locatePatternMultiScale(frame,
                template.getTemplate(), area.topLeft(), area.bottomRight(), 0);
        assertNotNull(result);
        return result.getMatchPercentage();
    }

    private static RawImageData frame(String path) throws IOException {
        byte[] png;
        try (InputStream stream = AllianceShopCardFrameTest.class.getResourceAsStream(path)) {
            png = Objects.requireNonNull(stream, "Missing test fixture: " + path).readAllBytes();
        }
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
}
