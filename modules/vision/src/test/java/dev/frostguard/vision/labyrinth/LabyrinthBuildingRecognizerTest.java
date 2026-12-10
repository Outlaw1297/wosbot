package dev.frostguard.vision.labyrinth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LabyrinthBuildingRecognizerTest {

    private static Path assetsRoot;
    private static Path ingameOverviewPath;

    @BeforeAll
    static void locateAssets() {
        Path repoRoot = findRepoRoot();
        assetsRoot = repoRoot.resolve("assets").resolve("labyrinth");
        ingameOverviewPath = repoRoot.resolve("modules/tasks/src/test/resources/labyrinth/labyrinth-overview-20261109.png");
        assertTrue(Files.isDirectory(assetsRoot), "Expected assets/labyrinth directory at " + assetsRoot);
        assertTrue(Files.isRegularFile(ingameOverviewPath), "Expected in-game overview fixture at " + ingameOverviewPath);
    }

    @Test
    void identifiesAllSixBuildingsAndEmitsStructuredJson() throws IOException {
        LabyrinthBuildingRecognizer recognizer = new LabyrinthBuildingRecognizer(
                assetsRoot, LabyrinthRecognitionConfig.load(assetsRoot.resolve("thresholds.properties")), (f, box) -> "");

        for (LabyrinthBuildingClass expected : LabyrinthBuildingClass.recognizableClasses()) {
            BufferedImage crop = ImageIO.read(
                    assetsRoot.resolve(expected.buildingId()).resolve("crops").resolve("ingame_primary.png").toFile());
            LabyrinthRecognitionResult result = recognizer.classifyBuildingCrop(crop, expected.displayName());

            assertEquals(expected, result.buildingClass(), "Expected " + expected.buildingId());
            assertEquals(expected.buildingId(), result.buildingId());
            assertEquals(expected.displayName(), result.buildingName());
            assertEquals(LabyrinthRecognitionResult.RecognitionMethod.VISUAL_AND_OCR, result.recognitionMethod());
            assertTrue(result.buildingDetected());
            assertTrue(result.labelDetected());
            assertTrue(result.confidence() >= 0.80, "Low confidence for " + expected.buildingId() + ": " + result.confidence());

            String json = result.toJson();
            assertTrue(json.contains("\"building_id\":\"" + expected.buildingId() + "\""));
            assertTrue(json.contains("\"recognition_method\":\"visual_and_ocr\""));
            assertTrue(json.contains("\"coordinate_system\":\"pixel\""));
        }
    }

    @Test
    void recognizesBuildingsWithoutVisibleLabels() throws IOException {
        LabyrinthBuildingRecognizer recognizer = new LabyrinthBuildingRecognizer(
                assetsRoot, LabyrinthRecognitionConfig.defaults(), (f, box) -> "");

        for (LabyrinthBuildingClass expected : LabyrinthBuildingClass.recognizableClasses()) {
            BufferedImage crop = ImageIO.read(
                    assetsRoot.resolve(expected.buildingId()).resolve("crops").resolve("ingame_primary.png").toFile());
            LabyrinthRecognitionResult result = recognizer.classifyBuildingCrop(crop, "");

            assertEquals(expected, result.buildingClass(), "Visual-only mismatch for " + expected.buildingId());
            assertEquals(LabyrinthRecognitionResult.RecognitionMethod.VISUAL_ONLY, result.recognitionMethod());
            assertTrue(result.buildingDetected());
            assertFalse(result.labelDetected());
        }
    }

    @Test
    void recognizesLabelsWhenBuildingIsPartiallyObscuredByFog() throws IOException {
        LabyrinthBuildingRecognizer recognizer = new LabyrinthBuildingRecognizer(
                assetsRoot, LabyrinthRecognitionConfig.defaults(), (f, box) -> "");

        BufferedImage earthlab = ImageIO.read(
                assetsRoot.resolve("earthlab").resolve("crops").resolve("ingame_primary.png").toFile());
        BufferedImage foggedHalf = applyPartialFog(earthlab, 0.55f);

        LabyrinthRecognitionResult visualOnly = recognizer.classifyBuildingCrop(foggedHalf, "");
        assertEquals(LabyrinthBuildingClass.EARTHLAB, visualOnly.buildingClass());

        BufferedImage heavilyObscured = uniformFog(200, 180, new Color(185, 195, 215));
        LabyrinthRecognitionResult labelFallback = recognizer.classifyBuildingCrop(heavilyObscured, "  gl0wstone  mlne ");
        assertEquals(LabyrinthBuildingClass.GLOWSTONE_MINE, labelFallback.buildingClass());
        assertEquals(LabyrinthRecognitionResult.RecognitionMethod.OCR_ONLY, labelFallback.recognitionMethod());
        assertTrue(labelFallback.labelDetected());
        assertFalse(labelFallback.buildingDetected());
    }

    @Test
    void heavyFogDoesNotCauseFalsePositives() {
        LabyrinthBuildingRecognizer recognizer = new LabyrinthBuildingRecognizer(
                assetsRoot, LabyrinthRecognitionConfig.defaults(), (f, box) -> "");

        BufferedImage fogFrame = uniformFog(720, 1280, new Color(190, 200, 220));
        List<LabyrinthRecognitionResult> detections = recognizer.recognize(fogFrame);
        assertTrue(detections.isEmpty(), "Heavy fog frame should not produce false positives: " + detections);

        LabyrinthRecognitionResult cropResult = recognizer.classifyBuildingCrop(
                uniformFog(200, 180, new Color(180, 190, 210)), "");
        assertEquals(LabyrinthBuildingClass.UNKNOWN, cropResult.buildingClass());
        assertEquals(LabyrinthRecognitionResult.RecognitionMethod.UNKNOWN, cropResult.recognitionMethod());
    }

    @Test
    void doesNotConfuseSimilarLookingBuildingsOrLabels() throws IOException {
        LabyrinthLabelMatcher matcher = new LabyrinthLabelMatcher(LabyrinthRecognitionConfig.defaults());
        assertEquals(LabyrinthBuildingClass.GLOWSTONE_MINE, matcher.match("Glowstone Mine").buildingClass());
        assertEquals(LabyrinthBuildingClass.DARK_FORGE, matcher.match("Dark Forge").buildingClass());
        assertEquals(LabyrinthBuildingClass.LAND_OF_THE_BRAVE, matcher.match("Land of the Brave").buildingClass());
        assertEquals(LabyrinthBuildingClass.LAND_OF_THE_BRAVE, matcher.match("Land of Heroes").buildingClass());
        assertEquals(LabyrinthBuildingClass.EARTHLAB, matcher.match("Research Center").buildingClass());
        assertEquals(LabyrinthBuildingClass.CAVE_OF_MONSTERS, matcher.match("Cave of Monsters Opens in 1d 03:38:31").buildingClass());
        assertEquals(LabyrinthBuildingClass.GAIA_HEART, matcher.match("Gaia Heart").buildingClass());

        // Cross-check every building crop does not classify as any other building.
        LabyrinthBuildingRecognizer recognizer = new LabyrinthBuildingRecognizer(
                assetsRoot, LabyrinthRecognitionConfig.defaults(), (f, box) -> "");
        Set<LabyrinthBuildingClass> seen = EnumSet.noneOf(LabyrinthBuildingClass.class);
        for (LabyrinthBuildingClass cls : LabyrinthBuildingClass.recognizableClasses()) {
            BufferedImage crop = ImageIO.read(
                    assetsRoot.resolve(cls.buildingId()).resolve("crops").resolve("guide_reference.png").toFile());
            LabyrinthRecognitionResult res = recognizer.classifyBuildingCrop(crop, "");
            assertEquals(cls, res.buildingClass(), "Confused building " + cls.buildingId() + " with " + res.buildingId());
            seen.add(res.buildingClass());
        }
        assertEquals(6, seen.size());
    }

    @Test
    void rejectsUnknownStructuresAndUnrelatedBuildingLabels() {
        LabyrinthLabelMatcher matcher = new LabyrinthLabelMatcher(LabyrinthRecognitionConfig.defaults());
        assertFalse(matcher.match("Infirmary").matched());
        assertFalse(matcher.match("Furnace Lv. 30").matched());
        assertFalse(matcher.match("Command Center").matched());
        assertFalse(matcher.match("Hall of Chiefs").matched());
        assertFalse(matcher.match("Frostdragon Tyrant").matched());

        // Synthetic non-Labyrinth checkerboard structure should return UNKNOWN.
        BufferedImage unknownStructure = new BufferedImage(200, 180, BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = unknownStructure.createGraphics();
        for (int y = 0; y < 180; y += 20) {
            for (int x = 0; x < 200; x += 20) {
                g.setColor(((x + y) / 20) % 2 == 0 ? Color.RED : Color.YELLOW);
                g.fillRect(x, y, 20, 20);
            }
        }
        g.dispose();

        LabyrinthBuildingRecognizer recognizer = new LabyrinthBuildingRecognizer(
                assetsRoot, LabyrinthRecognitionConfig.defaults(), (f, box) -> "");
        LabyrinthRecognitionResult result = recognizer.classifyBuildingCrop(unknownStructure, "Furnace");
        assertEquals(LabyrinthBuildingClass.UNKNOWN, result.buildingClass());
    }

    @Test
    void worksAcrossDifferentScreenshotResolutionsAndAggregatesMultipleFrames() throws IOException {
        BufferedImage baseOverview = ImageIO.read(ingameOverviewPath.toFile());
        LabyrinthBuildingRecognizer recognizer = new LabyrinthBuildingRecognizer(
                assetsRoot, LabyrinthRecognitionConfig.defaults(), (f, box) -> "");

        BufferedImage small = resize(baseOverview, 540, 960);
        BufferedImage large = resize(baseOverview, 1080, 1920);

        List<LabyrinthRecognitionResult> smallResults = recognizer.recognize(small);
        List<LabyrinthRecognitionResult> baseResults = recognizer.recognize(baseOverview);
        List<LabyrinthRecognitionResult> largeResults = recognizer.recognize(large);

        assertTrue(smallResults.size() >= 4, "Expected detections at 540x960, got " + smallResults.size());
        assertTrue(baseResults.size() >= 5, "Expected detections at 720x1280, got " + baseResults.size());
        assertTrue(largeResults.size() >= 5, "Expected detections at 1080x1920, got " + largeResults.size());

        // Multi-frame aggregation deduplicates buildings across frames.
        List<LabyrinthRecognitionResult> aggregated = recognizer.recognizeAcrossFrames(List.of(baseOverview, baseOverview));
        long distinctIds = aggregated.stream().map(LabyrinthRecognitionResult::buildingId).distinct().count();
        assertEquals(aggregated.size(), distinctIds, "Duplicate building detected across frames");
    }

    @Test
    void thresholdsCanBeAdjustedWithoutRecompilingSourceCode(@TempDir Path tempDir) throws IOException {
        Path customProps = tempDir.resolve("thresholds.properties");
        Files.writeString(customProps, """
                visual.min_confidence=0.95
                ocr.min_similarity=0.88
                combined.min_confidence=0.90
                """);
        LabyrinthRecognitionConfig cfg = LabyrinthRecognitionConfig.load(customProps);
        assertEquals(0.95, cfg.visualMinConfidence(), 1e-6);
        assertEquals(0.88, cfg.ocrMinSimilarity(), 1e-6);
        assertEquals(0.90, cfg.combinedMinConfidence(), 1e-6);
    }

    private static BufferedImage applyPartialFog(BufferedImage src, float alpha) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        g.setColor(new Color(200, 210, 230));
        // Obscure left half with fog while leaving right half visible.
        g.fillRect(0, 0, src.getWidth() / 2, src.getHeight());
        g.dispose();
        return out;
    }

    private static BufferedImage uniformFog(int width, int height, Color color) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = img.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.dispose();
        return img;
    }

    private static BufferedImage resize(BufferedImage src, int width, int height) {
        BufferedImage dst = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, width, height, null);
        g.dispose();
        return dst;
    }

    private static Path findRepoRoot() {
        Path cur = Path.of("").toAbsolutePath();
        while (cur != null) {
            if (Files.isDirectory(cur.resolve("assets").resolve("labyrinth"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        throw new IllegalStateException("Could not locate repository root containing assets/labyrinth");
    }
}
