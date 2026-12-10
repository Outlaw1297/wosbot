package dev.frostguard.vision.labyrinth;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.MatOfDouble;
import org.opencv.core.MatOfFloat;
import org.opencv.core.MatOfInt;
import org.opencv.core.Point;
import org.opencv.core.Rect;
import org.opencv.core.Size;
import org.opencv.imgproc.CLAHE;
import org.opencv.imgproc.Imgproc;

import nu.pattern.OpenCV;

/**
 * Fog-tolerant visual matcher for the six Labyrinth buildings using OpenCV.
 *
 * <p>Combines CLAHE contrast enhancement, full-crop and 4-quadrant partial
 * template correlation ({@code TM_CCOEFF_NORMED}), Sobel gradient silhouette
 * matching, and HSV color histogram similarity. Genuine in-game crops
 * ({@code ingame_*}) are weighted above structural guide references ({@code guide_*}).
 */
public final class LabyrinthVisualMatcher {

    static {
        OpenCV.loadLocally();
    }

    public record VisualScore(
            LabyrinthBuildingClass buildingClass,
            double confidence,
            double fullTemplateScore,
            double partialQuadrantScore,
            double edgeSilhouetteScore,
            double colorHistogramScore,
            LabyrinthBuildingClass.PixelBox detectedRegion,
            boolean fogObscured) {
    }

    private record ReferenceCrop(
            String name,
            boolean primaryIngame,
            Mat bgr,
            Mat enhancedGray,
            Mat edges,
            Mat hsvHist,
            List<Mat> quadrantGrays) {
    }

    private final LabyrinthRecognitionConfig config;
    private final Map<LabyrinthBuildingClass, List<ReferenceCrop>> references = new EnumMap<>(LabyrinthBuildingClass.class);

    public LabyrinthVisualMatcher(Path assetsRoot, LabyrinthRecognitionConfig config) {
        this.config = config == null ? LabyrinthRecognitionConfig.defaults() : config;
        loadReferences(assetsRoot);
    }

    public boolean hasReferencesFor(LabyrinthBuildingClass buildingClass) {
        List<ReferenceCrop> list = references.get(buildingClass);
        return list != null && !list.isEmpty();
    }

    /**
     * Classifies a single building crop (e.g., cropped around an island or region)
     * against all six Labyrinth building reference sets.
     */
    public VisualScore classifyCrop(BufferedImage cropImage) {
        if (cropImage == null || cropImage.getWidth() < 24 || cropImage.getHeight() < 24) {
            return new VisualScore(
                    LabyrinthBuildingClass.UNKNOWN, 0.0, 0.0, 0.0, 0.0, 0.0,
                    new LabyrinthBuildingClass.PixelBox(0, 0, 0, 0), true);
        }
        Mat bgr = toBgrMat(cropImage);
        Mat gray = new Mat();
        Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY);
        if (isHeavyFogFlat(gray)) {
            gray.release();
            bgr.release();
            return new VisualScore(
                    LabyrinthBuildingClass.UNKNOWN, 0.0, 0.0, 0.0, 0.0, 0.0,
                    new LabyrinthBuildingClass.PixelBox(0, 0, cropImage.getWidth(), cropImage.getHeight()),
                    true);
        }
        Mat enhanced = applyClahe(gray);
        Mat edges = computeEdges(enhanced);
        Mat hist = computeHsvHistogram(bgr);

        LabyrinthBuildingClass bestClass = LabyrinthBuildingClass.UNKNOWN;
        double bestScore = 0.0;
        double secondBest = 0.0;
        double bestFull = 0.0;
        double bestQuad = 0.0;
        double bestEdge = 0.0;
        double bestColor = 0.0;

        for (LabyrinthBuildingClass candidate : LabyrinthBuildingClass.recognizableClasses()) {
            List<ReferenceCrop> crops = references.get(candidate);
            if (crops == null || crops.isEmpty()) {
                continue;
            }
            double classBest = 0.0;
            double cFull = 0.0;
            double cQuad = 0.0;
            double cEdge = 0.0;
            double cColor = 0.0;

            for (ReferenceCrop ref : crops) {
                Mat resizedEnhanced = new Mat();
                Mat resizedEdges = new Mat();
                Imgproc.resize(enhanced, resizedEnhanced, ref.enhancedGray().size(), 0, 0, Imgproc.INTER_AREA);
                Imgproc.resize(edges, resizedEdges, ref.edges().size(), 0, 0, Imgproc.INTER_AREA);

                double fullCorr = normalizedCorrelation(resizedEnhanced, ref.enhancedGray());
                double quadCorr = bestPartialQuadrantScore(resizedEnhanced, ref.quadrantGrays());
                double edgeCorr = normalizedCorrelation(resizedEdges, ref.edges());
                double colorCorr = Math.max(0.0, Imgproc.compareHist(hist, ref.hsvHist(), Imgproc.HISTCMP_CORREL));

                resizedEnhanced.release();
                resizedEdges.release();

                double blended = blendScores(fullCorr, quadCorr, edgeCorr, colorCorr);
                // Prefer genuine in-game crops slightly over structural guide crops.
                double weighted = ref.primaryIngame() ? blended : blended * 0.96;
                if (weighted > classBest) {
                    classBest = weighted;
                    cFull = fullCorr;
                    cQuad = quadCorr;
                    cEdge = edgeCorr;
                    cColor = colorCorr;
                }
            }

            if (classBest > bestScore) {
                secondBest = bestScore;
                bestScore = classBest;
                bestClass = candidate;
                bestFull = cFull;
                bestQuad = cQuad;
                bestEdge = cEdge;
                bestColor = cColor;
            } else if (classBest > secondBest) {
                secondBest = classBest;
            }
        }

        gray.release();
        enhanced.release();
        edges.release();
        hist.release();
        bgr.release();

        LabyrinthBuildingClass.PixelBox box = new LabyrinthBuildingClass.PixelBox(
                0, 0, cropImage.getWidth(), cropImage.getHeight());
        boolean passesThreshold = bestScore >= config.visualMinConfidence()
                || bestQuad >= config.visualPartialQuadrantMinConfidence();
        boolean passesMargin = (bestScore - secondBest) >= config.visualMinMarginOverSecond()
                || bestScore >= 0.92;

        if (!passesThreshold || !passesMargin) {
            return new VisualScore(
                    LabyrinthBuildingClass.UNKNOWN, bestScore, bestFull, bestQuad, bestEdge, bestColor,
                    box, false);
        }
        return new VisualScore(
                bestClass, bestScore, bestFull, bestQuad, bestEdge, bestColor, box, false);
    }

    /**
     * Searches within a candidate search region of a full Labyrinth screenshot for
     * a specific building class using multi-scale template matching with CLAHE fog
     * preprocessing.
     */
    public VisualScore locateInRegion(
            BufferedImage fullFrame,
            LabyrinthBuildingClass targetClass,
            LabyrinthBuildingClass.PixelBox searchRegion) {
        List<ReferenceCrop> crops = references.get(targetClass);
        if (fullFrame == null || crops == null || crops.isEmpty()) {
            return new VisualScore(
                    LabyrinthBuildingClass.UNKNOWN, 0.0, 0.0, 0.0, 0.0, 0.0, searchRegion, false);
        }

        BufferedImage regionImg = fullFrame.getSubimage(
                searchRegion.x(), searchRegion.y(), searchRegion.width(), searchRegion.height());
        Mat regionBgr = toBgrMat(regionImg);
        Mat regionGray = new Mat();
        Imgproc.cvtColor(regionBgr, regionGray, Imgproc.COLOR_BGR2GRAY);
        if (isHeavyFogFlat(regionGray)) {
            regionGray.release();
            regionBgr.release();
            return new VisualScore(
                    LabyrinthBuildingClass.UNKNOWN, 0.0, 0.0, 0.0, 0.0, 0.0, searchRegion, true);
        }

        Mat regionEnhanced = applyClahe(regionGray);
        Mat regionEdges = computeEdges(regionEnhanced);

        double bestScore = 0.0;
        double bestFull = 0.0;
        double bestQuad = 0.0;
        double bestEdge = 0.0;
        double bestColor = 0.0;
        LabyrinthBuildingClass.PixelBox bestBox = searchRegion;

        // Scale references relative to 720x1280 canonical size so multi-resolution frames match cleanly.
        double scaleX = fullFrame.getWidth() / 720.0;
        double scaleY = fullFrame.getHeight() / 1280.0;
        double baseScale = (scaleX + scaleY) * 0.5;
        double[] scales = {baseScale * 0.85, baseScale, baseScale * 1.15};

        for (ReferenceCrop ref : crops) {
            for (double scale : scales) {
                int tw = Math.max(16, (int) Math.round(ref.enhancedGray().cols() * scale));
                int th = Math.max(16, (int) Math.round(ref.enhancedGray().rows() * scale));
                if (tw > regionEnhanced.cols() || th > regionEnhanced.rows()) {
                    // Fit inside search region if slightly larger.
                    double fit = Math.min(
                            (double) regionEnhanced.cols() / ref.enhancedGray().cols(),
                            (double) regionEnhanced.rows() / ref.enhancedGray().rows());
                    tw = Math.max(16, (int) Math.floor(ref.enhancedGray().cols() * fit));
                    th = Math.max(16, (int) Math.floor(ref.enhancedGray().rows() * fit));
                }
                if (tw > regionEnhanced.cols() || th > regionEnhanced.rows()) {
                    continue;
                }

                Mat scaledTpl = new Mat();
                Imgproc.resize(ref.enhancedGray(), scaledTpl, new Size(tw, th), 0, 0, Imgproc.INTER_AREA);
                Mat result = new Mat();
                Imgproc.matchTemplate(regionEnhanced, scaledTpl, result, Imgproc.TM_CCOEFF_NORMED);
                Core.MinMaxLocResult mmr = Core.minMaxLoc(result);
                Point loc = mmr.maxLoc;
                double fullCorr = Math.max(0.0, mmr.maxVal);

                Rect matchedRect = new Rect((int) loc.x, (int) loc.y, tw, th);
                Mat matchedEnhanced = new Mat(regionEnhanced, matchedRect);
                Mat matchedEdges = new Mat(regionEdges, matchedRect);
                Mat matchedBgr = new Mat(regionBgr, matchedRect);

                Mat resizedMatchEnhanced = new Mat();
                Mat resizedMatchEdges = new Mat();
                Imgproc.resize(matchedEnhanced, resizedMatchEnhanced, ref.enhancedGray().size(), 0, 0, Imgproc.INTER_AREA);
                Imgproc.resize(matchedEdges, resizedMatchEdges, ref.edges().size(), 0, 0, Imgproc.INTER_AREA);

                double quadCorr = bestPartialQuadrantScore(resizedMatchEnhanced, ref.quadrantGrays());
                double edgeCorr = normalizedCorrelation(resizedMatchEdges, ref.edges());
                Mat matchedHist = computeHsvHistogram(matchedBgr);
                double colorCorr = Math.max(0.0, Imgproc.compareHist(matchedHist, ref.hsvHist(), Imgproc.HISTCMP_CORREL));

                double blended = blendScores(fullCorr, quadCorr, edgeCorr, colorCorr);
                double weighted = ref.primaryIngame() ? blended : blended * 0.96;

                if (weighted > bestScore) {
                    bestScore = weighted;
                    bestFull = fullCorr;
                    bestQuad = quadCorr;
                    bestEdge = edgeCorr;
                    bestColor = colorCorr;
                    bestBox = new LabyrinthBuildingClass.PixelBox(
                            searchRegion.x() + matchedRect.x,
                            searchRegion.y() + matchedRect.y,
                            matchedRect.width,
                            matchedRect.height);
                }

                matchedHist.release();
                resizedMatchEnhanced.release();
                resizedMatchEdges.release();
                matchedEnhanced.release();
                matchedEdges.release();
                matchedBgr.release();
                result.release();
                scaledTpl.release();
            }
        }

        regionGray.release();
        regionEnhanced.release();
        regionEdges.release();
        regionBgr.release();

        return new VisualScore(
                bestScore >= config.visualMinConfidence()
                        || bestQuad >= config.visualPartialQuadrantMinConfidence()
                        ? targetClass
                        : LabyrinthBuildingClass.UNKNOWN,
                bestScore,
                bestFull,
                bestQuad,
                bestEdge,
                bestColor,
                bestBox,
                false);
    }

    private void loadReferences(Path assetsRoot) {
        if (assetsRoot == null || !Files.isDirectory(assetsRoot)) {
            return;
        }
        for (LabyrinthBuildingClass cls : LabyrinthBuildingClass.recognizableClasses()) {
            Path cropsDir = assetsRoot.resolve(cls.buildingId()).resolve("crops");
            if (!Files.isDirectory(cropsDir)) {
                continue;
            }
            List<ReferenceCrop> loaded = new ArrayList<>();
            try (Stream<Path> stream = Files.list(cropsDir)) {
                List<Path> files = stream
                        .filter(Files::isRegularFile)
                        .filter(LabyrinthVisualMatcher::isImageFile)
                        .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                        .toList();
                for (Path file : files) {
                    BufferedImage img = ImageIO.read(file.toFile());
                    if (img == null) {
                        continue;
                    }
                    String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                    boolean primaryIngame = name.startsWith("ingame_");
                    Mat bgr = toBgrMat(img);
                    Mat gray = new Mat();
                    Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY);
                    Mat enhanced = applyClahe(gray);
                    Mat edges = computeEdges(enhanced);
                    Mat hist = computeHsvHistogram(bgr);
                    List<Mat> quads = extractQuadrants(enhanced);
                    gray.release();
                    loaded.add(new ReferenceCrop(name, primaryIngame, bgr, enhanced, edges, hist, quads));
                }
            } catch (IOException ignored) {
                // Skip unreadable asset folders gracefully.
            }
            references.put(cls, loaded);
        }
    }

    private static boolean isImageFile(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg");
    }

    private static double blendScores(double fullCorr, double quadCorr, double edgeCorr, double colorCorr) {
        double structureScore = Math.max(fullCorr, quadCorr * 0.92);
        return Math.max(0.0, Math.min(1.0,
                0.45 * structureScore
                        + 0.25 * quadCorr
                        + 0.15 * edgeCorr
                        + 0.15 * colorCorr));
    }

    private boolean isHeavyFogFlat(Mat gray) {
        MatOfDouble mean = new MatOfDouble();
        MatOfDouble stddev = new MatOfDouble();
        Core.meanStdDev(gray, mean, stddev);
        double sd = stddev.get(0, 0)[0];
        mean.release();
        stddev.release();
        // Uniform fog/blank frames have very low intensity standard deviation.
        double flatness = 1.0 - Math.min(1.0, sd / 64.0);
        return flatness >= config.visualMaxFogFlatness();
    }

    private static Mat applyClahe(Mat gray) {
        CLAHE clahe = Imgproc.createCLAHE(2.5, new Size(8, 8));
        Mat dst = new Mat();
        clahe.apply(gray, dst);
        return dst;
    }

    private static Mat computeEdges(Mat enhancedGray) {
        Mat gradX = new Mat();
        Mat gradY = new Mat();
        Mat absX = new Mat();
        Mat absY = new Mat();
        Mat edges = new Mat();
        Imgproc.Sobel(enhancedGray, gradX, CvType.CV_16S, 1, 0, 3);
        Imgproc.Sobel(enhancedGray, gradY, CvType.CV_16S, 0, 1, 3);
        Core.convertScaleAbs(gradX, absX);
        Core.convertScaleAbs(gradY, absY);
        Core.addWeighted(absX, 0.5, absY, 0.5, 0, edges);
        gradX.release();
        gradY.release();
        absX.release();
        absY.release();
        return edges;
    }

    private static Mat computeHsvHistogram(Mat bgr) {
        Mat hsv = new Mat();
        Imgproc.cvtColor(bgr, hsv, Imgproc.COLOR_BGR2HSV);
        Mat hist = new Mat();
        Imgproc.calcHist(
                List.of(hsv),
                new MatOfInt(0, 1),
                new Mat(),
                hist,
                new MatOfInt(24, 16),
                new MatOfFloat(0f, 180f, 0f, 256f));
        Core.normalize(hist, hist, 0, 1, Core.NORM_MINMAX);
        hsv.release();
        return hist;
    }

    private static List<Mat> extractQuadrants(Mat mat) {
        int hw = mat.cols() / 2;
        int hh = mat.rows() / 2;
        if (hw < 8 || hh < 8) {
            return List.of(mat.clone());
        }
        return List.of(
                new Mat(mat, new Rect(0, 0, hw, hh)).clone(),
                new Mat(mat, new Rect(hw, 0, mat.cols() - hw, hh)).clone(),
                new Mat(mat, new Rect(0, hh, hw, mat.rows() - hh)).clone(),
                new Mat(mat, new Rect(hw, hh, mat.cols() - hw, mat.rows() - hh)).clone());
    }

    private static double bestPartialQuadrantScore(Mat candidateEnhanced, List<Mat> refQuadrants) {
        List<Mat> candQuads = extractQuadrants(candidateEnhanced);
        int count = Math.min(candQuads.size(), refQuadrants.size());
        double best = 0.0;
        double second = 0.0;
        for (int i = 0; i < count; i++) {
            Mat cq = candQuads.get(i);
            Mat rq = refQuadrants.get(i);
            Mat resized = new Mat();
            Imgproc.resize(cq, resized, rq.size(), 0, 0, Imgproc.INTER_AREA);
            double score = normalizedCorrelation(resized, rq);
            resized.release();
            if (score > best) {
                second = best;
                best = score;
            } else if (score > second) {
                second = score;
            }
        }
        for (Mat m : candQuads) {
            m.release();
        }
        // Average top two quadrants so one accidental fog patch doesn't dominate while
        // still tolerating 50% fog occlusion over the other half of the building.
        return count >= 2 ? (best * 0.65 + second * 0.35) : best;
    }

    private static double normalizedCorrelation(Mat a, Mat b) {
        if (a.cols() != b.cols() || a.rows() != b.rows()) {
            return 0.0;
        }
        Mat res = new Mat();
        Imgproc.matchTemplate(a, b, res, Imgproc.TM_CCOEFF_NORMED);
        double val = res.get(0, 0)[0];
        res.release();
        return Double.isNaN(val) ? 0.0 : Math.max(0.0, Math.min(1.0, val));
    }

    private static Mat toBgrMat(BufferedImage source) {
        BufferedImage bgrImage;
        if (source.getType() == BufferedImage.TYPE_3BYTE_BGR
                && source.getRaster().getParent() == null) {
            bgrImage = source;
        } else {
            bgrImage = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_3BYTE_BGR);
            Graphics2D g = bgrImage.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, 0, 0, null);
            g.dispose();
        }
        byte[] data = ((DataBufferByte) bgrImage.getRaster().getDataBuffer()).getData();
        Mat mat = new Mat(bgrImage.getHeight(), bgrImage.getWidth(), CvType.CV_8UC3);
        mat.put(0, 0, data);
        return mat;
    }
}
