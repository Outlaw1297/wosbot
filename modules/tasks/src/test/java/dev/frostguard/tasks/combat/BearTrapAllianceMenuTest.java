package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/** Frames of 2026-12-29, when an Alliance Notice kept an account away from the trap. */
class BearTrapAllianceMenuTest {

    private static final String NOTICE = "alliance-notice-20261229.png";
    private static final String MENU = "alliance-menu-20261229.png";
    private static final String WORLD = "world-at-trap-20261229.png";

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void closesTheNoticeThatCoversTheMenu() {
        for (TemplatesEnum entry : List.of(TemplatesEnum.ALLIANCE_WAR_BUTTON, TemplatesEnum.ALLIANCE_TERRITORY_BUTTON)) {
            Frames frames = new Frames(entry, NOTICE, NOTICE);
            assertTrue(BearTrapAllianceMenu.find(frames).isFound());
            assertEquals(List.of("open", "close"), frames.steps);
        }
    }

    @Test
    void anOpenMenuNeedsNoLookForTheNotice() {
        Frames frames = new Frames(TemplatesEnum.ALLIANCE_TERRITORY_BUTTON, MENU, MENU);
        assertTrue(BearTrapAllianceMenu.find(frames).isFound());
        assertEquals(0, frames.reads);
    }

    @Test
    void opensTheMenuAgainAndOtherwiseReturnsToTheMap() {
        Frames second = new Frames(TemplatesEnum.ALLIANCE_WAR_BUTTON, WORLD, MENU);
        assertTrue(BearTrapAllianceMenu.find(second).isFound());
        assertEquals(List.of("open", "missing 1", "back", "open"), second.steps);

        Frames never = new Frames(TemplatesEnum.ALLIANCE_WAR_BUTTON, WORLD, WORLD);
        assertFalse(BearTrapAllianceMenu.find(never).isFound());
        assertEquals(List.of("open", "missing 1", "back", "open", "missing 2", "back"), never.steps);
    }

    @Test
    void onlyTheWorldMapConfirmsTheJumpToTheTrap() {
        assertTrue(search(WORLD, TemplatesEnum.GAME_HOME_WORLD).isFound());
        assertFalse(search(MENU, TemplatesEnum.GAME_HOME_WORLD).isFound());
    }

    private static final class Frames implements BearTrapAllianceMenu.Screen {
        private final TemplatesEnum entry;
        private final List<String> openings;
        private final List<String> steps = new ArrayList<>();
        private String shown;
        private int opened;
        private int reads;

        private Frames(TemplatesEnum entry, String... openings) {
            this.entry = entry;
            this.openings = List.of(openings);
        }

        @Override
        public void openAlliance() {
            steps.add("open");
            shown = openings.get(opened++);
        }

        @Override
        public ImageSearchResultData findEntry() {
            return search(shown, entry);
        }

        @Override
        public String noticeTitle() {
            reads++;
            AreaData area = CommonGameAreas.ALLIANCE_NOTICE_TITLE;
            try {
                return OcrEngine.recognizeText(raw(shown), area.topLeft(), area.bottomRight(),
                        CommonOCRSettings.SURVIVOR_STATUS_BUILDING_NAME_SETTINGS);
            } catch (OcrException exception) {
                throw new IllegalStateException(exception);
            }
        }

        @Override
        public void closeNotice() {
            steps.add("close");
            shown = MENU;
        }

        @Override
        public void backToMap() {
            steps.add("back");
        }

        @Override
        public void missing(int attempt) {
            steps.add("missing " + attempt);
        }
    }

    private static ImageSearchResultData search(String frame, TemplatesEnum template) {
        return OpenCvPatternLocator.locatePattern(bytes(frame), template, new PointData(0, 0),
                new PointData(720, 1280), BearTrapAllianceMenu.ENTRY_SEARCH.getThreshold());
    }

    private static RawImageData raw(String frame) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes(frame)));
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
            return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static byte[] bytes(String name) {
        try (InputStream stream = BearTrapAllianceMenuTest.class.getResourceAsStream("/events/bearhunt/" + name)) {
            return Objects.requireNonNull(stream, name).readAllBytes();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
