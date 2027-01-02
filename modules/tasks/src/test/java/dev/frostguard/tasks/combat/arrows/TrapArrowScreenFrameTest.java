package dev.frostguard.tasks.combat.arrows;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.tasks.combat.arrows.TrapArrowScreen.Enhancement;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/** Saved frames of four accounts from 2026-12-26 to 2026-12-31. Everything outside the areas under test is black. */
class TrapArrowScreenFrameTest {

    private record Digit(String frame, int x) {
    }

    private static final Map<Character, Digit> DIGITS = Map.of(
            '2', new Digit("trap1-room-more-arrows", 382), '3', new Digit("trap2-room", 369),
            '4', new Digit("trap1-partly-filled", 382), '5', new Digit("trap1-room", 382),
            '6', new Digit("trap1-room", 369), '9', new Digit("trap1-room-more-arrows", 369));

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void readsTrapsWithRoom() {
        assertEquals(Optional.of(new Enhancement(1, false, 0, 65)), screen("trap1-room").enhancement());
        assertEquals(Optional.of(new Enhancement(1, false, 0, 92)), screen("trap1-room-more-arrows").enhancement());
        assertEquals(Optional.of(new Enhancement(2, false, 0, 36)), screen("trap2-room").enhancement());
    }

    @Test
    void readsAPartlyFilledTrap() {
        assertEquals(Optional.of(new Enhancement(1, false, 1, 64)), screen("trap1-partly-filled").enhancement());
    }

    @Test
    void readsTheRedZeroOfAnAccountWithoutArrows() {
        assertEquals(Optional.of(new Enhancement(1, false, 65, 0)), screen("trap1-no-arrows").enhancement());
    }

    @Test
    void readsTheSelectedAmountOnlyInItsOwnWindow() {
        assertEquals(OptionalInt.of(1), screen("amount-one").amount());
        assertEquals(OptionalInt.of(65), screen("amount-all").amount());
        assertEquals(OptionalInt.empty(), screen("trap1-room").amount());
        assertEquals(OptionalInt.empty(), screen(cover("amount-all", AreaData.of(520, 680, 640, 730))).amount());
        assertEquals(Optional.empty(), screen("amount-all").enhancement());
    }

    /** The 7 is not read, and on 2026-12-31 a donation of 27 arrows stopped there. */
    @Test
    void knowsThatAllArrowsAreSelectedWithoutReadingTheAmount() {
        assertEquals(OptionalInt.empty(), screen("amount-seven").amount());
        assertTrue(screen("amount-seven").isAllSelected());
        assertTrue(screen("amount-all").isAllSelected());
        assertFalse(screen("amount-one").isAllSelected());
        assertFalse(screen("trap1-room").isAllSelected());
        assertFalse(screen(cover("amount-all", AreaData.of(180, 405, 540, 460))).isAllSelected());
    }

    @Test
    void readsFullTrapsAlthoughContributeStaysBlue() {
        assertEquals(Optional.of(new Enhancement(2, true, 0, 65)), screen("trap2-full").enhancement());
        assertEquals(Optional.of(new Enhancement(1, true, 0, 36)), screen("trap1-full").enhancement());
    }

    /** The saved frames show six digits. They are put together to counts that no frame has. */
    @Test
    void readsCountsOfSeveralDigits() {
        List<String> counts = new ArrayList<>(List.of("554", "545", "595", "236", "495", "2655", "5454", "9942",
                "3355", "56565"));
        for (char first : DIGITS.keySet()) {
            for (char second : DIGITS.keySet()) {
                counts.add("" + first + second);
            }
        }
        assertEquals(List.of(), misread(counts));
    }

    /** The Tesseract that Linux installs does not read a lone 9 and takes a lone 4 for a 7. */
    @Test
    void readsCountsOfOneDigit() {
        assumeTrue(System.getProperty("os.name").startsWith("Windows"));

        assertEquals(List.of(), misread(DIGITS.keySet().stream().map(String::valueOf).toList()));
    }

    private static List<String> misread(List<String> counts) {
        List<String> misread = new ArrayList<>();
        for (String count : counts) {
            String read = screen(withArrows(count)).enhancement().map(window -> String.valueOf(window.arrows()))
                    .orElse("nothing");
            if (!read.equals(count)) {
                misread.add(count + " as " + read);
            }
        }
        return misread;
    }

    private static BufferedImage withArrows(String count) {
        BufferedImage saved = image("trap1-room");
        BufferedImage changed = image("trap1-room");
        Graphics2D graphics = changed.createGraphics();
        graphics.setColor(new Color(saved.getRGB(300, 950)));
        graphics.fillRect(300, 932, 160, 36);
        int x = 325 + (2 - count.length()) * 6;
        graphics.drawImage(saved.getSubimage(325, 932, 33, 36), x, 932, null);
        x += 44;
        for (char digit : count.toCharArray()) {
            Digit source = DIGITS.get(digit);
            graphics.drawImage(image(source.frame()).getSubimage(source.x(), 932, digit == '4' ? 15 : 13, 36),
                    x, 932, null);
            x += 13;
        }
        graphics.dispose();
        return changed;
    }

    @Test
    void readsNothingWhenSomethingCoversTheWindow() {
        assertEquals(Optional.empty(), screen("bonus-table-open").enhancement());
        assertEquals(Optional.empty(), screen("trap-window").enhancement());
    }

    @Test
    void readsNothingWhenTheArrowsOrTheProgressAreHidden() {
        assertEquals(Optional.empty(), screen(cover("trap1-room", AreaData.of(300, 930, 480, 970))).enhancement());
        assertEquals(Optional.empty(), screen(cover("trap1-room", AreaData.of(200, 620, 520, 660))).enhancement());
    }

    @Test
    void findsTheEnhancementButtonInEveryLayout() {
        for (String name : List.of("trap-window", "trap-window-second")) {
            PointData button = screen(name).enhancementButton().orElseThrow().getPoint();
            assertTrue(button.getX() < 340 && button.getY() > 1040, name + button);
        }
        PointData button = screen("trap-window-dismantle").enhancementButton().orElseThrow().getPoint();
        assertTrue(button.getX() > 380 && button.getY() > 1040, button.toString());
    }

    @Test
    void neverTakesEnableDismantleOrRewardsForTheEnhancementButton() {
        BufferedImage normal = cover("trap-window", AreaData.of(160, 1030, 360, 1100));
        BufferedImage dismantle = cover("trap-window-dismantle", AreaData.of(365, 1030, 565, 1100));

        assertEquals(Optional.empty(), screen(normal).enhancementButton());
        assertEquals(Optional.empty(), screen(dismantle).enhancementButton());
    }

    @Test
    void goesToTheFirstTrapThatIsBuilt() {
        assertTrue(screen("territory").isTerritory());
        assertFalse(screen("trap1-room").isTerritory());
        assertEquals(359, middle(screen("territory").goToTrapButton().orElseThrow()));
        assertEquals(359, middle(screen("territory").goToTrapButton(1).orElseThrow()));
        assertEquals(541, middle(screen("territory").goToTrapButton(2).orElseThrow()));
        assertEquals(541, middle(screen(cover("territory", AreaData.of(520, 330, 665, 390))).goToTrapButton()
                .orElseThrow()));
        assertEquals(Optional.empty(), screen("trap1-room").goToTrapButton());
        assertEquals(Optional.empty(), screen("trap1-room").goToTrapButton(1));
    }

    private static int middle(AreaData area) {
        return (area.topLeft().getY() + area.bottomRight().getY()) / 2;
    }

    private static BufferedImage cover(String name, AreaData area) {
        BufferedImage image = image(name);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(79, 166, 252));
        graphics.fillRect(area.topLeft().getX(), area.topLeft().getY(),
                area.bottomRight().getX() - area.topLeft().getX(), area.bottomRight().getY() - area.topLeft().getY());
        graphics.dispose();
        return image;
    }

    private static BufferedImage image(String name) {
        try (InputStream stream = TrapArrowScreenFrameTest.class
                .getResourceAsStream("/combat/arrows/" + name + ".png")) {
            return ImageIO.read(stream);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static TrapArrowScreen screen(String name) {
        return screen(image(name));
    }

    private static TrapArrowScreen screen(BufferedImage image) {
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int index = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[index++] = (byte) (rgb >> 16);
                rgba[index++] = (byte) (rgb >> 8);
                rgba[index++] = (byte) rgb;
                rgba[index++] = (byte) 255;
            }
        }
        return new TrapArrowScreen(RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32),
                TrapArrowScreenFrameTest::text);
    }

    private static String text(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text;
        } catch (OcrException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
