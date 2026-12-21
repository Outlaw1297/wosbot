package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.ocr.OcrEngine;

class PetSkillsCooldownOcrFrameTest {

    private static final String DAY_FRAME = "/pets/pet-skill-day-cooldown-20260810.png";
    /** Treasure selected on 21 Dec 2026, redacted outside the Pet Skill window. */
    private static final String TREASURE_FRAME = "/pets/treasure-selected-cooldown-20261221.png";
    private static final Duration TREASURE_COOLDOWN = Duration.ofHours(6).plusMinutes(41).plusSeconds(44);

    @Test
    void readsSelectedTreasureCooldownBehindItsLabel() throws Exception {
        RawImageData frame = rgbaFrame(loadFrame(TREASURE_FRAME));

        String line = OcrEngine.recognizeText(
                frame,
                PetSkillsRoutine.SELECTED_SKILL_COOLDOWN.topLeft(),
                PetSkillsRoutine.SELECTED_SKILL_COOLDOWN.bottomRight(),
                CommonOCRSettings.RED_DURATION_SETTINGS);

        assertTrue(PetSkillCooldownText.isCooldown(line), () -> "Rejected detail line: " + line);
        assertEquals(TREASURE_COOLDOWN, PetSkillCooldownText.parse(line));
    }

    @Test
    void readsTreasureIconClock() throws Exception {
        RawImageData frame = rgbaFrame(loadFrame(TREASURE_FRAME));

        String clock = OcrEngine.recognizeText(
                frame,
                PetSkillsRoutine.TREASURE_COOLDOWN_OCR_AREA.topLeft(),
                PetSkillsRoutine.TREASURE_COOLDOWN_OCR_AREA.bottomRight(),
                CommonOCRSettings.RED_DURATION_SETTINGS);

        assertTrue(PetSkillCooldownText.isCooldown(clock), () -> "Rejected icon clock: " + clock);
        assertEquals(TREASURE_COOLDOWN, PetSkillCooldownText.parse(clock));
    }

    @Test
    void selectedCooldownLineLeavesRoomForADayPrefix() throws Exception {
        BufferedImage image = loadFrame(TREASURE_FRAME);
        AreaData line = PetSkillsRoutine.SELECTED_SKILL_COOLDOWN;
        int[] red = redColumns(image, line);

        // A centred "1d " prefix (two glyphs and a space, about 30 px) adds
        // about 15 px on each side of the measured line.
        assertTrue(red[1] + 15 + 8 <= line.bottomRight().col(),
                () -> "Red line ends at x=" + red[1] + "; box ends at " + line.bottomRight().col());
    }

    @Test
    void dayLongTreasureIconClockFitsItsBoxLikeTheGatheringClock() throws Exception {
        int[] gathering = redRows(loadFrame(DAY_FRAME), PetSkillsRoutine.GATHERING_COOLDOWN_OCR_AREA);
        int[] treasureSingle = redRows(loadFrame(TREASURE_FRAME), PetSkillsRoutine.TREASURE_COOLDOWN_OCR_AREA);
        int[] staminaSingle = redRows(loadFrame(DAY_FRAME), PetSkillsRoutine.STAMINA_COOLDOWN_OCR_AREA);
        int rowOffset = treasureSingle[0] - staminaSingle[0];

        AreaData treasure = PetSkillsRoutine.TREASURE_COOLDOWN_OCR_AREA;
        assertTrue(treasure.topLeft().row() <= gathering[0] + rowOffset);
        assertTrue(treasure.bottomRight().row() >= gathering[1] + rowOffset + 1);
    }

    @Test
    void readsSingleLineStaminaCooldown() throws Exception {
        BufferedImage image = loadFrame(DAY_FRAME);

        String clock = OcrEngine.recognizeText(
                rgbaFrame(image),
                PetSkillsRoutine.STAMINA_COOLDOWN_OCR_AREA.topLeft(),
                PetSkillsRoutine.STAMINA_COOLDOWN_OCR_AREA.bottomRight(),
                CommonOCRSettings.RED_DURATION_SETTINGS);

        assertEquals(
                Duration.ofHours(13).plusMinutes(10).plusSeconds(32),
                GameTimeUtils.parseDuration(clock));
        assertTrue(PetSkillCooldownText.isCooldown(clock), () -> "Rejected clock: " + clock);
    }

    @Test
    void readsGatheringDayCooldownAcrossTwoLines() throws Exception {
        BufferedImage image = loadFrame(DAY_FRAME);

        RawImageData frame = rgbaFrame(image);
        String timer = OcrEngine.recognizeText(
                frame,
                PetSkillsRoutine.GATHERING_COOLDOWN_OCR_AREA.topLeft(),
                PetSkillsRoutine.GATHERING_COOLDOWN_OCR_AREA.bottomRight(),
                CommonOCRSettings.RED_MULTILINE_DURATION_SETTINGS);

        assertTrue(PetSkillCooldownText.isCooldown(timer), () -> "Rejected timer: " + timer);
        assertEquals(
                Duration.ofDays(1).plusHours(10).plusMinutes(14).plusSeconds(57),
                PetSkillCooldownText.parse(timer));
    }

    @Test
    void distinguishesLearnedSkillTilesFromEmptySlots() throws Exception {
        BufferedImage image = loadFrame(DAY_FRAME);

        assertTrue(hasSkillTile(image, PetSkillsRoutine.PetSkill.STAMINA));
        assertTrue(hasSkillTile(image, PetSkillsRoutine.PetSkill.GATHERING));
        assertFalse(hasSkillTile(image, PetSkillsRoutine.PetSkill.FOOD));
        assertFalse(hasSkillTile(image, PetSkillsRoutine.PetSkill.TREASURE));
    }

    private boolean hasSkillTile(BufferedImage image, PetSkillsRoutine.PetSkill skill) {
        return PetSkillsRoutine.hasDistinctiveSkillTilePixels(
                image,
                new AreaData(skill.getTopLeft(), skill.getBottomRight()));
    }

    private BufferedImage loadFrame(String resource) throws Exception {
        return ImageIO.read(Objects.requireNonNull(getClass().getResourceAsStream(resource)));
    }

    /** First and last row holding red clock glyphs inside the area. */
    private static int[] redRows(BufferedImage image, AreaData area) {
        int first = -1;
        int last = -1;
        for (int y = area.topLeft().row(); y < area.bottomRight().row(); y++) {
            for (int x = area.topLeft().col(); x < area.bottomRight().col(); x++) {
                if (isClockRed(image.getRGB(x, y))) {
                    first = first < 0 ? y : first;
                    last = y;
                    break;
                }
            }
        }
        assertTrue(first >= 0, "No red clock glyphs in " + area);
        return new int[] {first, last};
    }

    /** First and last column holding red glyphs on the area's rows, across the whole frame width. */
    private static int[] redColumns(BufferedImage image, AreaData area) {
        int first = -1;
        int last = -1;
        for (int x = 0; x < image.getWidth(); x++) {
            for (int y = area.topLeft().row(); y < area.bottomRight().row(); y++) {
                if (isClockRed(image.getRGB(x, y))) {
                    first = first < 0 ? x : first;
                    last = x;
                    break;
                }
            }
        }
        assertTrue(first >= 0, "No red glyphs on the rows of " + area);
        return new int[] {first, last};
    }

    private static boolean isClockRed(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return r > 200 && g < 110 && b < 110;
    }

    private RawImageData rgbaFrame(BufferedImage image) {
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
