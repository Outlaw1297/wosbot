package dev.frostguard.tasks.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;

/** Saved Labyrinth Shop frames from the live purchases on 2026-12-25. */
class LabyrinthShopFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @ParameterizedTest
    @CsvSource({
            "shop, 114364",
            "shop-scrolled, 114364",
            "mithril-sold-out, 111864",
            "list-sold-out, 104864"
    })
    void readsTheGlowstoneBalanceOnTheSelectedShop(String frame, int expected) throws Exception {
        assertTrue(find(frame, TemplatesEnum.SHOP_LABYRINTH_TAB_SELECTED, CommonGameAreas.SHOP_FOOTER));
        assertEquals(expected, amount(frame, LabyrinthShopRoutine.SHOP_BALANCE));
    }

    @ParameterizedTest
    @CsvSource({
            "shop, MITHRIL, false",
            "shop, REFINED_FIRE_CRYSTAL, false",
            "shop, MYTHIC_GENERAL_HERO_SHARD, false",
            "shop-scrolled, MYTHIC_GENERAL_HERO_SHARD, false",
            "mithril-sold-out, MITHRIL, true",
            "mithril-sold-out, REFINED_FIRE_CRYSTAL, false",
            "list-sold-out, MITHRIL, true",
            "list-sold-out, REFINED_FIRE_CRYSTAL, true",
            "list-sold-out, MYTHIC_GENERAL_HERO_SHARD, true"
    })
    void findsEachCardAndItsSoldOutState(String frame, LabyrinthShopItem item, boolean soldOut)
            throws Exception {
        ImageSearchResultData icon = icon(frame, item);

        assertTrue(icon.isFound(), () -> item + " " + icon);
        assertEquals(soldOut, find(frame, TemplatesEnum.MYSTERY_SHOP_SOLD_OUT,
                LabyrinthShopRoutine.priceArea(icon.getPoint())));
    }

    @Test
    void doesNotFindItemsThatAreScrolledAway() throws Exception {
        assertFalse(icon("shop-scrolled", LabyrinthShopItem.MITHRIL).isFound());
        assertFalse(icon("shop-scrolled", LabyrinthShopItem.REFINED_FIRE_CRYSTAL).isFound());
    }

    @ParameterizedTest
    @CsvSource({
            "buy-mithril-1, MITHRIL, 2500",
            "buy-crystal-1, REFINED_FIRE_CRYSTAL, 1500",
            "buy-crystal-3, REFINED_FIRE_CRYSTAL, 4500",
            "buy-shard-1, MYTHIC_GENERAL_HERO_SHARD, 500",
            "buy-shard-5, MYTHIC_GENERAL_HERO_SHARD, 2500"
    })
    void readsTheItemAndTotalInTheBuyDialog(String frame, LabyrinthShopItem expected, int total)
            throws Exception {
        String title = text(frame, LabyrinthShopRoutine.DIALOG_TITLE, CommonOCRSettings.BUTTON_LABEL_SETTINGS);

        for (LabyrinthShopItem item : LabyrinthShopItem.values()) {
            assertEquals(item == expected, item.isNamed(title), () -> item + " read from: " + title);
        }
        assertEquals(total, amount(frame, LabyrinthShopRoutine.DIALOG_TOTAL));
        assertFalse(find(frame, TemplatesEnum.SHOP_LABYRINTH_TAB_SELECTED, CommonGameAreas.SHOP_FOOTER),
                "An open dialog must not pass as the shop page");
    }

    @Test
    void findsTheUnselectedTabOnlyInTheSwipedFooter() throws Exception {
        assertTrue(find("tabs-swiped", TemplatesEnum.SHOP_LABYRINTH_TAB, CommonGameAreas.SHOP_FOOTER));
        assertFalse(find("tabs-swiped", TemplatesEnum.SHOP_LABYRINTH_TAB_SELECTED,
                CommonGameAreas.SHOP_FOOTER));
        assertFalse(find("shop", TemplatesEnum.SHOP_LABYRINTH_TAB, CommonGameAreas.SHOP_FOOTER));
    }

    private static ImageSearchResultData icon(String frame, LabyrinthShopItem item) throws Exception {
        return OpenCvPatternLocator.locatePatternMono(resource(frame), item.icon(),
                LabyrinthShopRoutine.SHELF.topLeft(), LabyrinthShopRoutine.SHELF.bottomRight(),
                LabyrinthShopRoutine.MATCH_THRESHOLD);
    }

    private static boolean find(String frame, TemplatesEnum template, AreaData area) throws Exception {
        return OpenCvPatternLocator.locatePattern(resource(frame), template,
                area.topLeft(), area.bottomRight(), LabyrinthShopRoutine.MATCH_THRESHOLD).isFound();
    }

    private static Integer amount(String frame, AreaData area) throws Exception {
        return LabyrinthShopRoutine.parseAmount(text(frame, area, CommonOCRSettings.WHITE_AMOUNT_SETTINGS));
    }

    private static String text(String frame, AreaData area, OcrSettingsData settings) throws Exception {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(resource(frame)));
        return OcrEngine.recognizeText(rgbaFrame(image), area.topLeft(), area.bottomRight(), settings);
    }

    private static byte[] resource(String frame) throws IOException {
        String path = "/economy/labyrinth-shop-" + frame + ".png";
        try (InputStream stream = LabyrinthShopFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, "Missing " + path).readAllBytes();
        }
    }

    private static RawImageData rgbaFrame(BufferedImage image) {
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
