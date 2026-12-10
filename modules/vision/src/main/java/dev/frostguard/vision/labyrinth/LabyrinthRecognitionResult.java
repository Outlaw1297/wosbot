package dev.frostguard.vision.labyrinth;

import java.util.Locale;

/**
 * Structured recognition output for a detected Labyrinth building.
 *
 * <p>Coordinates are pixel-based in the input screenshot's coordinate space
 * ({@code coordinateSystem = "pixel"}) and represent the detected building
 * region, not the text label below it.
 */
public record LabyrinthRecognitionResult(
        LabyrinthBuildingClass buildingClass,
        String buildingId,
        String buildingName,
        RecognitionMethod recognitionMethod,
        double confidence,
        boolean labelDetected,
        boolean buildingDetected,
        Coordinates coordinates,
        String coordinateSystem) {

    public enum RecognitionMethod {
        VISUAL_AND_OCR("visual_and_ocr"),
        VISUAL_ONLY("visual_only"),
        OCR_ONLY("ocr_only"),
        UNKNOWN("unknown");

        private final String jsonValue;

        RecognitionMethod(String jsonValue) {
            this.jsonValue = jsonValue;
        }

        public String jsonValue() {
            return jsonValue;
        }
    }

    public record Coordinates(int x, int y, int width, int height) {
        public LabyrinthBuildingClass.PixelBox toPixelBox() {
            return new LabyrinthBuildingClass.PixelBox(x, y, width, height);
        }
    }

    public static LabyrinthRecognitionResult unknown(Coordinates coordinates, double confidence) {
        return new LabyrinthRecognitionResult(
                LabyrinthBuildingClass.UNKNOWN,
                LabyrinthBuildingClass.UNKNOWN.buildingId(),
                LabyrinthBuildingClass.UNKNOWN.displayName(),
                RecognitionMethod.UNKNOWN,
                clamp(confidence),
                false,
                false,
                coordinates,
                "pixel");
    }

    public String toJson() {
        return String.format(
                Locale.ROOT,
                "{\"building_id\":\"%s\",\"building_name\":\"%s\",\"recognition_method\":\"%s\","
                        + "\"confidence\":%.4f,\"label_detected\":%s,\"building_detected\":%s,"
                        + "\"coordinate_system\":\"%s\","
                        + "\"coordinates\":{\"x\":%d,\"y\":%d,\"width\":%d,\"height\":%d}}",
                escape(buildingId),
                escape(buildingName),
                recognitionMethod.jsonValue(),
                clamp(confidence),
                labelDetected,
                buildingDetected,
                escape(coordinateSystem),
                coordinates.x(),
                coordinates.y(),
                coordinates.width(),
                coordinates.height());
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
