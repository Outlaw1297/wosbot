package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Objects;

import javax.imageio.ImageIO;

import dev.frostguard.api.configs.PolarTerrorExpertBonusState;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.ocr.OcrEngine;
import org.junit.jupiter.api.Test;

class PolarRewardDetailsLayoutTest {

    @Test
    void persistsConfirmedExpertBonusAndUsesItsMapping() {
        PolarRewardDetailsLayout.Resolution resolution = PolarRewardDetailsLayout.resolve(
                PolarTerrorExpertBonusState.NOT_DEFINED, true);

        assertEquals(PolarTerrorExpertBonusState.EXIST, resolution.effectiveState());
        assertEquals(PolarRewardDetailsLayout.Mapping.CONFIRMED_EXPERT_BONUS, resolution.mapping());
        assertTrue(resolution.persistExistence());
    }

    @Test
    void keepsInconclusiveProbeTransientAndUsesLegacyMapping() {
        PolarRewardDetailsLayout.Resolution resolution = PolarRewardDetailsLayout.resolve(
                PolarTerrorExpertBonusState.NOT_DEFINED, false);

        assertEquals(PolarTerrorExpertBonusState.NOT_CONFIRMED, resolution.effectiveState());
        assertEquals(PolarRewardDetailsLayout.Mapping.NO_EXPERT_BONUS, resolution.mapping());
        assertFalse(resolution.persistExistence());
    }

    @Test
    void respectsManualOverridesWithoutProbingOrPersisting() {
        PolarRewardDetailsLayout.Resolution exists = PolarRewardDetailsLayout.resolve(
                PolarTerrorExpertBonusState.EXIST, false);
        PolarRewardDetailsLayout.Resolution missing = PolarRewardDetailsLayout.resolve(
                PolarTerrorExpertBonusState.MISSING, true);

        assertEquals(PolarRewardDetailsLayout.Mapping.CONFIRMED_EXPERT_BONUS, exists.mapping());
        assertEquals(PolarRewardDetailsLayout.Mapping.NO_EXPERT_BONUS, missing.mapping());
        assertFalse(exists.persistExistence());
        assertFalse(missing.persistExistence());
    }

    @Test
    void readsTheNoExpertLayoutFromASavedRewardDialog() throws Exception {
        PolarRewardDetailsLayout.Reading reading = PolarRewardDetailsLayout.read(
                PolarTerrorExpertBonusState.NOT_DEFINED, frameReader("rewards-without-expert-20261226"));

        assertEquals(7, reading.remaining());
        assertEquals(PolarRewardDetailsLayout.Mapping.NO_EXPERT_BONUS, reading.resolution().mapping());
        assertFalse(reading.resolution().persistExistence());
    }

    @Test
    void leavesTheCountUnknownOnABeastRewardDialog() throws Exception {
        PolarRewardDetailsLayout.Reading reading = PolarRewardDetailsLayout.read(
                PolarTerrorExpertBonusState.NOT_DEFINED, frameReader("beast-rewards-20261220"));

        assertNull(reading.remaining());
        assertFalse(reading.resolution().persistExistence());
    }

    @Test
    void usesTheExpertBonusPositionWithoutSavingItWhenOnlyTheCountIsRead() {
        PolarRewardDetailsLayout.Reading reading = PolarRewardDetailsLayout.read(
                PolarTerrorExpertBonusState.NOT_DEFINED,
                reader(false, Map.of(PolarRewardDetailsLayout.Mapping.CONFIRMED_EXPERT_BONUS, 4)));

        assertEquals(4, reading.remaining());
        assertEquals(PolarRewardDetailsLayout.Mapping.CONFIRMED_EXPERT_BONUS, reading.resolution().mapping());
        assertFalse(reading.resolution().persistExistence());
    }

    @Test
    void readsOnlyTheConfiguredLayout() {
        PolarRewardDetailsLayout.Reading reading = PolarRewardDetailsLayout.read(
                PolarTerrorExpertBonusState.MISSING,
                reader(true, Map.of(PolarRewardDetailsLayout.Mapping.CONFIRMED_EXPERT_BONUS, 4)));

        assertNull(reading.remaining());
        assertEquals(PolarRewardDetailsLayout.Mapping.NO_EXPERT_BONUS, reading.resolution().mapping());
    }

    private static PolarRewardDetailsLayout.Reader reader(
            boolean expertBonus, Map<PolarRewardDetailsLayout.Mapping, Integer> counts) {
        return new PolarRewardDetailsLayout.Reader() {
            @Override
            public boolean expertBonusVisible() {
                return expertBonus;
            }

            @Override
            public Integer specialRewards(PolarRewardDetailsLayout.Mapping mapping) {
                return counts.get(mapping);
            }
        };
    }

    private static PolarRewardDetailsLayout.Reader frameReader(String name) throws IOException {
        RawImageData frame;
        try (InputStream stream = PolarRewardDetailsLayoutTest.class.getResourceAsStream(
                "/polarterror/" + name + ".png")) {
            frame = rgbaFrame(ImageIO.read(Objects.requireNonNull(stream, name)));
        }
        return new PolarRewardDetailsLayout.Reader() {
            @Override
            public boolean expertBonusVisible() {
                return PolarRewardDetailsLayout.isExpertBonus(ocr(frame, CommonGameAreas.POLAR_EXPERT_BONUS_HEADER,
                        CommonOCRSettings.POLAR_EXPERT_BONUS_SETTINGS));
            }

            @Override
            public Integer specialRewards(PolarRewardDetailsLayout.Mapping mapping) {
                String text = ocr(frame, PolarRewardDetailsLayout.headerArea(mapping),
                        CommonOCRSettings.POLAR_SPECIAL_REWARDS_SETTINGS);
                return PolarRewardDetailsLayout.isSpecialRewards(text)
                        ? PolarRewardDetailsLayout.specialRewardsCount(text) : null;
            }
        };
    }

    private static String ocr(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            return OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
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
