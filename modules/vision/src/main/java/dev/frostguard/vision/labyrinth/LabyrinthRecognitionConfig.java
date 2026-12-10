package dev.frostguard.vision.labyrinth;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Externalized confidence and deduplication thresholds for Labyrinth recognition.
 * Can be adjusted via {@code assets/labyrinth/thresholds.properties} without recompiling.
 */
public record LabyrinthRecognitionConfig(
        double visualMinConfidence,
        double visualPartialQuadrantMinConfidence,
        double visualMinMarginOverSecond,
        double visualMaxFogFlatness,
        double ocrMinSimilarity,
        double ocrMinMarginOverSecond,
        double combinedMinConfidence,
        double dedupIouThreshold,
        double dedupCenterDistanceRatio) {

    public static LabyrinthRecognitionConfig defaults() {
        return new LabyrinthRecognitionConfig(
                0.62,
                0.58,
                0.06,
                0.88,
                0.72,
                0.10,
                0.60,
                0.35,
                0.10);
    }

    public static LabyrinthRecognitionConfig load(Path propertiesFile) {
        LabyrinthRecognitionConfig d = defaults();
        if (propertiesFile == null || !Files.isRegularFile(propertiesFile)) {
            return d;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(propertiesFile)) {
            props.load(in);
        } catch (IOException e) {
            return d;
        }
        return new LabyrinthRecognitionConfig(
                parseDouble(props, "visual.min_confidence", d.visualMinConfidence),
                parseDouble(props, "visual.partial_quadrant_min_confidence", d.visualPartialQuadrantMinConfidence),
                parseDouble(props, "visual.min_margin_over_second", d.visualMinMarginOverSecond),
                parseDouble(props, "visual.max_fog_flatness", d.visualMaxFogFlatness),
                parseDouble(props, "ocr.min_similarity", d.ocrMinSimilarity),
                parseDouble(props, "ocr.min_margin_over_second", d.ocrMinMarginOverSecond),
                parseDouble(props, "combined.min_confidence", d.combinedMinConfidence),
                parseDouble(props, "dedup.iou_threshold", d.dedupIouThreshold),
                parseDouble(props, "dedup.center_distance_ratio", d.dedupCenterDistanceRatio));
    }

    private static double parseDouble(Properties props, String key, double fallback) {
        String raw = props.getProperty(key);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
