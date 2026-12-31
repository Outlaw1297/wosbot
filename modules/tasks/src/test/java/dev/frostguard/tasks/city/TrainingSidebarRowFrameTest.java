package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * The 2026-12-15 frame is a live City sidebar left scrolled so Building Queue is
 * off the top; everything outside the sidebar list is blacked out. The 2026-12-09
 * frame shows research rows where the removed fixed camp boxes used to read.
 * The 2026-12-16 frame is a live sidebar, reduced to its list, whose Lancer camp
 * was upgrading; the former box cut its "Upgrading" descenders.
 */
class TrainingSidebarRowFrameTest {

    private static final String SCROLLED = "/city/training-sidebar-scrolled-20261215.png";
    private static final String TIMERS_ONLY = "/city/training-sidebar-timers-20261209.png";
    private static final String LANCER_UPGRADING = "/city/training-sidebar-lancer-upgrading-20261216.png";
    private static final String MISSING_COLON = "/city/training-sidebar-missing-colon-20261220.png";

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void readsEachCampFromItsOwnRowOnAScrolledSidebar() throws IOException, OcrException {
        byte[] png = bytes(SCROLLED);
        RawImageData frame = rgbaFrame(png);

        AreaData infantry = rowText(png, SidebarDestination.INFANTRY_CAMP);
        AreaData lancer = rowText(png, SidebarDestination.LANCER_CAMP);
        AreaData marksman = rowText(png, SidebarDestination.MARKSMAN_CAMP);

        String infantryState = OcrEngine.recognizeText(
                frame, infantry.topLeft(), infantry.bottomRight(), LeftMenuTextSettings.ORANGE_SETTINGS);
        assertTrue(infantryState.toLowerCase(Locale.ROOT).contains("upgrad"),
                () -> "Infantry row should read Upgrading, got '" + infantryState + "'");

        assertEquals(Duration.ofHours(2).plusMinutes(26).plusSeconds(54), timer(frame, lancer));
        assertEquals(Duration.ofHours(9).plusMinutes(30).plusSeconds(50), timer(frame, marksman));
    }

    @Test
    void upgradingCampRowKeepsItsDescendersInTheTextArea() throws IOException, OcrException {
        byte[] png = bytes(LANCER_UPGRADING);
        RawImageData frame = rgbaFrame(png);

        AreaData lancer = rowText(png, SidebarDestination.LANCER_CAMP);
        String lancerState = OcrEngine.recognizeText(
                frame, lancer.topLeft(), lancer.bottomRight(), LeftMenuTextSettings.ORANGE_SETTINGS);
        assertTrue(lancerState.toLowerCase(Locale.ROOT).contains("upgrad"),
                () -> "Lancer row should read Upgrading, got '" + lancerState + "'");

        assertEquals(Duration.ofHours(3).plusMinutes(50).plusSeconds(51),
                timer(frame, rowText(png, SidebarDestination.INFANTRY_CAMP)));
        assertEquals(Duration.ofHours(3).plusMinutes(51).plusSeconds(52),
                timer(frame, rowText(png, SidebarDestination.MARKSMAN_CAMP)));
    }

    @Test
    void readsACampTimerWhoseProgressBarHidesOneColon() throws IOException, OcrException {
        byte[] png = bytes(MISSING_COLON);
        RawImageData frame = rgbaFrame(png);

        AreaData marksman = rowText(png, SidebarDestination.MARKSMAN_CAMP);
        String text = OcrEngine.recognizeText(
                frame, marksman.topLeft(), marksman.bottomRight(), LeftMenuTextSettings.WHITE_DURATION);
        assertEquals("05:4422", text.trim());
        assertEquals(Duration.ofHours(5).plusMinutes(44).plusSeconds(22), TrainingSidebarRow.timer(text));
        assertEquals(Duration.ofHours(5).plusMinutes(43).plusSeconds(12),
                timer(frame, rowText(png, SidebarDestination.LANCER_CAMP)));
    }

    @Test
    void idleCampRowHasNoTimer() throws IOException, OcrException {
        byte[] png = bytes(MISSING_COLON);
        AreaData infantry = rowText(png, SidebarDestination.INFANTRY_CAMP);
        String text = OcrEngine.recognizeText(rgbaFrame(png), infantry.topLeft(), infantry.bottomRight(),
                LeftMenuTextSettings.WHITE_DURATION);

        assertNull(TrainingSidebarRow.timer(text), () -> "Idle row read as a timer: '" + text + "'");
    }

    @Test
    void campRowsSitAboveTheResearchRowsTheOldFixedBoxesRead() throws IOException {
        byte[] png = bytes(SCROLLED);

        AreaData marksman = rowText(png, SidebarDestination.MARKSMAN_CAMP);
        AreaData oldFixedMarksman = new AreaData(new PointData(161, 708), new PointData(289, 739));

        assertTrue(marksman.bottomRight().getY() < oldFixedMarksman.topLeft().getY(),
                () -> "Marksman row text should end above y=708, ends at " + marksman.bottomRight().getY());
    }

    @Test
    void oldFixedBoxesReadResearchIdleWhileTheCampsAreOffScreen() throws IOException, OcrException {
        byte[] png = bytes(TIMERS_ONLY);
        RawImageData frame = rgbaFrame(png);

        // Neither camp row is on this Dec 9 frame, yet its old fixed box holds a research row's "Idle".
        assertFalse(icon(png, SidebarDestination.LANCER_CAMP).isFound());
        assertFalse(icon(png, SidebarDestination.MARKSMAN_CAMP).isFound());
        assertEquals("idle", readWhite(frame, 636, 664));
        assertEquals("idle", readWhite(frame, 708, 739));
    }

    @Test
    void campRowsOutOfViewHaveNoTextArea() throws IOException {
        byte[] png = bytes(TIMERS_ONLY);

        assertNull(TrainingSidebarRow.textArea(icon(png, SidebarDestination.INFANTRY_CAMP)));
        assertNull(TrainingSidebarRow.textArea(icon(png, SidebarDestination.LANCER_CAMP)));
    }

    @Test
    void missedIconHasNoTextArea() {
        assertNull(TrainingSidebarRow.textArea(ImageSearchResultData.miss()));
        assertNull(TrainingSidebarRow.textArea(null));
    }

    private static String readWhite(RawImageData frame, int top, int bottom) throws OcrException {
        return OcrEngine.recognizeText(frame, new PointData(161, top), new PointData(289, bottom),
                LeftMenuTextSettings.WHITE_SETTINGS).trim().toLowerCase(Locale.ROOT);
    }

    private static Duration timer(RawImageData frame, AreaData row) throws OcrException {
        String text = OcrEngine.recognizeText(
                frame, row.topLeft(), row.bottomRight(), LeftMenuTextSettings.WHITE_DURATION);
        Duration remaining = TrainingSidebarRow.timer(text);
        assertNotNull(remaining, () -> "Timer not accepted: '" + text + "'");
        return remaining;
    }

    private static AreaData rowText(byte[] png, SidebarDestination camp) {
        ImageSearchResultData hit = icon(png, camp);
        assertTrue(hit.isFound(), () -> camp + " icon not found; score=" + hit.getMatchScore());
        AreaData area = TrainingSidebarRow.textArea(hit);
        assertNotNull(area);
        assertFalse(area.topLeft().getY() < 300, () -> camp + " text area starts above the sidebar list");
        return area;
    }

    private static ImageSearchResultData icon(byte[] png, SidebarDestination camp) {
        return OpenCvPatternLocator.locatePattern(
                png,
                camp.rowIcon(),
                TrainingSidebarRow.ICON_COLUMN.topLeft(),
                TrainingSidebarRow.ICON_COLUMN.bottomRight(),
                TrainingSidebarRow.ICON_THRESHOLD);
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream stream = TrainingSidebarRowFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, "Missing test fixture: " + path).readAllBytes();
        }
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
}
