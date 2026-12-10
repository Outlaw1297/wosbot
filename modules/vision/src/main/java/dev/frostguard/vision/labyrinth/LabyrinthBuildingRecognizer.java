package dev.frostguard.vision.labyrinth;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.vision.ocr.TesseractOcrProvider;

/**
 * Recognizes the six Whiteout Survival Labyrinth buildings from one or more
 * screenshots, prioritizing visual building recognition with OCR label matching
 * as secondary confirmation.
 */
public final class LabyrinthBuildingRecognizer {

    @FunctionalInterface
    public interface LabelOcrReader {
        String readText(BufferedImage frame, LabyrinthBuildingClass.PixelBox labelRegion);
    }

    private final LabyrinthRecognitionConfig config;
    private final LabyrinthVisualMatcher visualMatcher;
    private final LabyrinthLabelMatcher labelMatcher;
    private final LabelOcrReader ocrReader;

    public LabyrinthBuildingRecognizer(Path assetsRoot) {
        this(assetsRoot, LabyrinthRecognitionConfig.load(assetsRoot.resolve("thresholds.properties")), null);
    }

    public LabyrinthBuildingRecognizer(
            Path assetsRoot,
            LabyrinthRecognitionConfig config,
            LabelOcrReader ocrReader) {
        this.config = config == null ? LabyrinthRecognitionConfig.defaults() : config;
        this.visualMatcher = new LabyrinthVisualMatcher(assetsRoot, this.config);
        this.labelMatcher = new LabyrinthLabelMatcher(this.config);
        this.ocrReader = ocrReader != null ? ocrReader : LabyrinthBuildingRecognizer::defaultTesseractReader;
    }

    public LabyrinthRecognitionConfig config() {
        return config;
    }

    /**
     * Recognizes all visible Labyrinth buildings in a single screenshot.
     * Returned coordinates always represent the detected building region (not the label).
     */
    public List<LabyrinthRecognitionResult> recognize(BufferedImage frame) {
        if (frame == null) {
            return List.of();
        }
        int width = frame.getWidth();
        int height = frame.getHeight();
        List<LabyrinthRecognitionResult> rawDetections = new ArrayList<>();

        for (LabyrinthBuildingClass cls : LabyrinthBuildingClass.recognizableClasses()) {
            LabyrinthBuildingClass.PixelBox buildingSearch = cls.buildingSearchRegion().toPixelBox(width, height);
            LabyrinthBuildingClass.PixelBox labelSearch = cls.labelSearchRegion().toPixelBox(width, height);

            // 1. Visual building recognition first.
            LabyrinthVisualMatcher.VisualScore visual = visualMatcher.locateInRegion(frame, cls, buildingSearch);
            boolean buildingDetected = visual.buildingClass() == cls;

            // 2. OCR label recognition as secondary confirmation / fallback when building is fogged.
            String rawLabel = ocrReader.readText(frame, labelSearch);
            LabyrinthLabelMatcher.LabelMatch labelMatch = labelMatcher.match(rawLabel);
            boolean labelConfirmed = labelMatch.matched() && labelMatch.buildingClass() == cls;

            LabyrinthRecognitionResult result = combine(cls, visual, buildingDetected, labelMatch, labelConfirmed);
            if (result.buildingClass() != LabyrinthBuildingClass.UNKNOWN) {
                rawDetections.add(result);
            }
        }

        return deduplicate(rawDetections, width, height);
    }

    /**
     * Classifies a standalone building crop (optionally with an accompanying OCR label).
     * Returns {@link LabyrinthBuildingClass#UNKNOWN} when confidence is insufficient.
     */
    public LabyrinthRecognitionResult classifyBuildingCrop(BufferedImage buildingCrop, String optionalLabelText) {
        LabyrinthVisualMatcher.VisualScore visual = visualMatcher.classifyCrop(buildingCrop);
        boolean buildingDetected = visual.buildingClass() != LabyrinthBuildingClass.UNKNOWN;

        LabyrinthLabelMatcher.LabelMatch labelMatch = labelMatcher.match(optionalLabelText);
        boolean labelMatched = labelMatch.matched();

        LabyrinthRecognitionResult.Coordinates coords = new LabyrinthRecognitionResult.Coordinates(
                visual.detectedRegion().x(),
                visual.detectedRegion().y(),
                visual.detectedRegion().width(),
                visual.detectedRegion().height());

        if (buildingDetected && labelMatched && visual.buildingClass() == labelMatch.buildingClass()) {
            double conf = Math.min(1.0, visual.confidence() * 0.70 + labelMatch.similarity() * 0.30 + 0.05);
            return new LabyrinthRecognitionResult(
                    visual.buildingClass(),
                    visual.buildingClass().buildingId(),
                    visual.buildingClass().displayName(),
                    LabyrinthRecognitionResult.RecognitionMethod.VISUAL_AND_OCR,
                    conf,
                    true,
                    true,
                    coords,
                    "pixel");
        }
        if (buildingDetected) {
            return new LabyrinthRecognitionResult(
                    visual.buildingClass(),
                    visual.buildingClass().buildingId(),
                    visual.buildingClass().displayName(),
                    LabyrinthRecognitionResult.RecognitionMethod.VISUAL_ONLY,
                    visual.confidence(),
                    false,
                    true,
                    coords,
                    "pixel");
        }
        if (labelMatched && !visual.fogObscured() && labelMatch.similarity() >= config.ocrMinSimilarity()) {
            double conf = Math.min(1.0, labelMatch.similarity() * 0.85);
            if (conf >= config.combinedMinConfidence()) {
                return new LabyrinthRecognitionResult(
                        labelMatch.buildingClass(),
                        labelMatch.buildingClass().buildingId(),
                        labelMatch.buildingClass().displayName(),
                        LabyrinthRecognitionResult.RecognitionMethod.OCR_ONLY,
                        conf,
                        true,
                        false,
                        coords,
                        "pixel");
            }
        }
        if (labelMatched && visual.fogObscured() && labelMatch.similarity() >= config.ocrMinSimilarity()) {
            double conf = Math.min(1.0, labelMatch.similarity() * 0.82);
            if (conf >= config.combinedMinConfidence()) {
                return new LabyrinthRecognitionResult(
                        labelMatch.buildingClass(),
                        labelMatch.buildingClass().buildingId(),
                        labelMatch.buildingClass().displayName(),
                        LabyrinthRecognitionResult.RecognitionMethod.OCR_ONLY,
                        conf,
                        true,
                        false,
                        coords,
                        "pixel");
            }
        }
        return LabyrinthRecognitionResult.unknown(coords, Math.max(visual.confidence(), labelMatch.similarity()));
    }

    /**
     * Aggregates detections across multiple screenshots (e.g. as animated fog moves)
     * and deduplicates so each building is reported at most once with its highest-confidence result.
     */
    public List<LabyrinthRecognitionResult> recognizeAcrossFrames(List<BufferedImage> frames) {
        if (frames == null || frames.isEmpty()) {
            return List.of();
        }
        Map<LabyrinthBuildingClass, LabyrinthRecognitionResult> bestByClass =
                new EnumMap<>(LabyrinthBuildingClass.class);
        int refWidth = 720;
        int refHeight = 1280;

        for (BufferedImage frame : frames) {
            if (frame == null) {
                continue;
            }
            refWidth = frame.getWidth();
            refHeight = frame.getHeight();
            for (LabyrinthRecognitionResult r : recognize(frame)) {
                bestByClass.merge(r.buildingClass(), r, (a, b) ->
                        scorePriority(b) > scorePriority(a) ? b : a);
            }
        }

        return deduplicate(new ArrayList<>(bestByClass.values()), refWidth, refHeight);
    }

    private LabyrinthRecognitionResult combine(
            LabyrinthBuildingClass target,
            LabyrinthVisualMatcher.VisualScore visual,
            boolean buildingDetected,
            LabyrinthLabelMatcher.LabelMatch labelMatch,
            boolean labelConfirmed) {
        LabyrinthBuildingClass.PixelBox box = visual.detectedRegion();
        LabyrinthRecognitionResult.Coordinates coords = new LabyrinthRecognitionResult.Coordinates(
                box.x(), box.y(), box.width(), box.height());

        if (buildingDetected && labelConfirmed) {
            double confidence = Math.min(1.0, visual.confidence() * 0.70 + labelMatch.similarity() * 0.30 + 0.05);
            return new LabyrinthRecognitionResult(
                    target, target.buildingId(), target.displayName(),
                    LabyrinthRecognitionResult.RecognitionMethod.VISUAL_AND_OCR,
                    confidence, true, true, coords, "pixel");
        }
        if (buildingDetected) {
            return new LabyrinthRecognitionResult(
                    target, target.buildingId(), target.displayName(),
                    LabyrinthRecognitionResult.RecognitionMethod.VISUAL_ONLY,
                    visual.confidence(), false, true, coords, "pixel");
        }
        if (labelConfirmed) {
            double confidence = Math.min(1.0, labelMatch.similarity() * 0.85);
            if (confidence >= config.combinedMinConfidence()) {
                return new LabyrinthRecognitionResult(
                        target, target.buildingId(), target.displayName(),
                        LabyrinthRecognitionResult.RecognitionMethod.OCR_ONLY,
                        confidence, true, false, coords, "pixel");
            }
        }
        return LabyrinthRecognitionResult.unknown(coords, visual.confidence());
    }

    private List<LabyrinthRecognitionResult> deduplicate(
            List<LabyrinthRecognitionResult> detections,
            int imageWidth,
            int imageHeight) {
        List<LabyrinthRecognitionResult> sorted = new ArrayList<>(detections);
        sorted.sort(Comparator.comparingDouble(LabyrinthBuildingRecognizer::scorePriority).reversed());

        double maxDist = Math.hypot(imageWidth, imageHeight) * config.dedupCenterDistanceRatio();
        List<LabyrinthRecognitionResult> kept = new ArrayList<>();

        for (LabyrinthRecognitionResult candidate : sorted) {
            boolean duplicate = false;
            LabyrinthBuildingClass.PixelBox candBox = candidate.coordinates().toPixelBox();
            for (LabyrinthRecognitionResult existing : kept) {
                if (existing.buildingClass() == candidate.buildingClass()) {
                    duplicate = true;
                    break;
                }
                LabyrinthBuildingClass.PixelBox existBox = existing.coordinates().toPixelBox();
                double iou = candBox.iou(existBox);
                double dist = Math.hypot(
                        candBox.centerX() - existBox.centerX(),
                        candBox.centerY() - existBox.centerY());
                if (iou >= config.dedupIouThreshold() || dist <= maxDist) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                kept.add(candidate);
            }
        }
        return kept;
    }

    private static double scorePriority(LabyrinthRecognitionResult r) {
        double methodBonus = switch (r.recognitionMethod()) {
            case VISUAL_AND_OCR -> 0.08;
            case VISUAL_ONLY -> 0.04;
            case OCR_ONLY -> 0.0;
            case UNKNOWN -> -1.0;
        };
        return r.confidence() + methodBonus;
    }

    private static final TesseractOcrProvider DEFAULT_OCR = new TesseractOcrProvider();

    private static String defaultTesseractReader(
            BufferedImage frame,
            LabyrinthBuildingClass.PixelBox labelRegion) {
        try {
            int x = Math.max(0, Math.min(frame.getWidth() - 1, labelRegion.x()));
            int y = Math.max(0, Math.min(frame.getHeight() - 1, labelRegion.y()));
            int w = Math.max(1, Math.min(frame.getWidth() - x, labelRegion.width()));
            int h = Math.max(1, Math.min(frame.getHeight() - y, labelRegion.height()));
            BufferedImage crop = frame.getSubimage(x, y, w, h);
            OcrSettingsData settings = OcrSettingsData.builder()
                    .allowedGlyphs("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz ")
                    .textLayout(OcrSettingsData.TextLayout.SPARSE)
                    .build();
            String text = DEFAULT_OCR.recognizeText(crop, settings);
            return text == null ? "" : text;
        } catch (Throwable ignored) {
            return "";
        }
    }
}
