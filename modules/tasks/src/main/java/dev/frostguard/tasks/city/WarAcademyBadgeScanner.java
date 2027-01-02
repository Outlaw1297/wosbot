package dev.frostguard.tasks.city;

import java.util.ArrayList;
import java.util.List;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * War Academy progress badges are small white glyphs on node art. Overlapping
 * tiles miss them, so candidates come from clustered near-white badge pixels.
 */
final class WarAcademyBadgeScanner {

    static final OcrSettingsData BADGE_OCR = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SPARSE)
            .allowedGlyphs("0123456789/MAXmax")
            .build();

    // Fire Crystal 7/10 digits can fall below 175 on the red node art.
    private static final int MIN_CHANNEL = 160;
    private static final int MAX_SPREAD = 55;
    private static final int MIN_GLYPH_PIXELS = 8;
    private static final int MAX_GLYPH_PIXELS = 500;
    private static final int MIN_GLYPH_WIDTH = 3;
    private static final int MAX_GLYPH_WIDTH = 30;
    private static final int MIN_GLYPH_HEIGHT = 8;
    private static final int MAX_GLYPH_HEIGHT = 26;
    private static final int MERGE_GAP = 10;
    private static final int MIN_BADGE_WIDTH = 16;
    private static final int MAX_BADGE_WIDTH = 80;
    private static final int DEDUP_DISTANCE = 24;

    record Hit(PointData tap, String badgeText) {
    }

    private WarAcademyBadgeScanner() {
    }

    static String nearestBadge(RawImageData frame, AreaData tree, PointData tap) {
        if (frame == null || tree == null || tap == null) {
            return "";
        }
        int[] nearest = null;
        int best = Integer.MAX_VALUE;
        for (int[] box : badgeBoxes(frame, tree)) {
            int dx = ((box[0] + box[2]) / 2) - tap.getX();
            int dy = ((box[1] + box[3]) / 2) - tap.getY();
            int distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                nearest = box;
            }
        }
        if (nearest == null || best > 90 * 90) {
            return "";
        }
        return readBadge(frame, nearest);
    }

    static List<Hit> incompleteHits(RawImageData frame, AreaData tree) {
        List<Hit> found = new ArrayList<>();
        if (frame == null || tree == null) {
            return found;
        }
        for (int[] box : badgeBoxes(frame, tree)) {
            String text = readBadge(frame, box);
            if (WarAcademyBadgeParser.maxed(text)) {
                continue;
            }
            if (WarAcademyBadgeParser.parse(text).filter(WarAcademyBadgeParser.Badge::incomplete).isEmpty()) {
                continue;
            }
            PointData tap = new PointData((box[0] + box[2]) / 2, (box[1] + box[3]) / 2);
            if (found.stream().noneMatch(existing -> near(existing.tap(), tap))) {
                found.add(new Hit(tap, text));
            }
        }
        return found;
    }

    private static List<int[]> badgeBoxes(RawImageData frame, AreaData tree) {
        int left = Math.max(0, tree.topLeft().getX());
        int top = Math.max(0, tree.topLeft().getY());
        int right = Math.min(frame.getWidth(), tree.bottomRight().getX());
        int bottom = Math.min(frame.getHeight(), tree.bottomRight().getY());
        boolean[] seen = new boolean[frame.getWidth() * frame.getHeight()];
        List<int[]> glyphs = new ArrayList<>();
        int[] stackX = new int[frame.getWidth() * frame.getHeight()];
        int[] stackY = new int[stackX.length];
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int index = y * frame.getWidth() + x;
                if (seen[index] || !badgePixel(frame, x, y)) {
                    continue;
                }
                int stackSize = 0;
                stackX[stackSize] = x;
                stackY[stackSize] = y;
                stackSize++;
                seen[index] = true;
                int minX = x;
                int minY = y;
                int maxX = x;
                int maxY = y;
                int pixels = 0;
                while (stackSize > 0) {
                    stackSize--;
                    int cx = stackX[stackSize];
                    int cy = stackY[stackSize];
                    pixels++;
                    minX = Math.min(minX, cx);
                    minY = Math.min(minY, cy);
                    maxX = Math.max(maxX, cx);
                    maxY = Math.max(maxY, cy);
                    for (int ny = cy - 1; ny <= cy + 1; ny++) {
                        for (int nx = cx - 1; nx <= cx + 1; nx++) {
                            if (nx < left || ny < top || nx >= right || ny >= bottom) {
                                continue;
                            }
                            int neighbor = ny * frame.getWidth() + nx;
                            if (!seen[neighbor] && badgePixel(frame, nx, ny)) {
                                seen[neighbor] = true;
                                stackX[stackSize] = nx;
                                stackY[stackSize] = ny;
                                stackSize++;
                            }
                        }
                    }
                }
                int width = maxX - minX + 1;
                int height = maxY - minY + 1;
                if (pixels >= MIN_GLYPH_PIXELS && pixels <= MAX_GLYPH_PIXELS
                        && width >= MIN_GLYPH_WIDTH && width <= MAX_GLYPH_WIDTH
                        && height >= MIN_GLYPH_HEIGHT && height <= MAX_GLYPH_HEIGHT) {
                    glyphs.add(new int[] {minX, minY, maxX, maxY});
                }
            }
        }
        return mergeGlyphs(glyphs);
    }

    private static List<int[]> mergeGlyphs(List<int[]> glyphs) {
        List<int[]> groups = new ArrayList<>();
        for (int[] glyph : glyphs) {
            groups.add(glyph.clone());
        }
        boolean merged = true;
        while (merged) {
            merged = false;
            List<int[]> next = new ArrayList<>();
            boolean[] used = new boolean[groups.size()];
            for (int i = 0; i < groups.size(); i++) {
                if (used[i]) {
                    continue;
                }
                int[] current = groups.get(i).clone();
                for (int j = i + 1; j < groups.size(); j++) {
                    if (used[j]) {
                        continue;
                    }
                    int[] other = groups.get(j);
                    int currentMidY = (current[1] + current[3]) / 2;
                    int otherMidY = (other[1] + other[3]) / 2;
                    if (other[0] <= current[2] + MERGE_GAP
                            && other[2] >= current[0] - MERGE_GAP
                            && Math.abs(otherMidY - currentMidY) <= MERGE_GAP) {
                        current[0] = Math.min(current[0], other[0]);
                        current[1] = Math.min(current[1], other[1]);
                        current[2] = Math.max(current[2], other[2]);
                        current[3] = Math.max(current[3], other[3]);
                        used[j] = true;
                        merged = true;
                    }
                }
                next.add(current);
            }
            groups = next;
        }
        List<int[]> badges = new ArrayList<>();
        for (int[] group : groups) {
            int width = group[2] - group[0] + 1;
            if (width >= MIN_BADGE_WIDTH && width <= MAX_BADGE_WIDTH) {
                badges.add(group);
            }
        }
        return badges;
    }

    private static boolean badgePixel(RawImageData frame, int x, int y) {
        int rgb = pixel(frame, x, y);
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        int min = Math.min(red, Math.min(green, blue));
        int max = Math.max(red, Math.max(green, blue));
        return min >= MIN_CHANNEL && max - min <= MAX_SPREAD;
    }

    private static int pixel(RawImageData frame, int x, int y) {
        byte[] data = frame.getData();
        int bpp = frame.getBpp();
        if (bpp == 32 || bpp == 4) {
            int offset = (y * frame.getWidth() + x) * 4;
            int red = data[offset] & 0xFF;
            int green = data[offset + 1] & 0xFF;
            int blue = data[offset + 2] & 0xFF;
            return (red << 16) | (green << 8) | blue;
        }
        if (bpp == 16 || bpp == 2) {
            int offset = (y * frame.getWidth() + x) * 2;
            int packed = ((data[offset + 1] & 0xFF) << 8) | (data[offset] & 0xFF);
            int red = ((packed >> 11) & 0x1F) << 3;
            int green = ((packed >> 5) & 0x3F) << 2;
            int blue = (packed & 0x1F) << 3;
            return (red << 16) | (green << 8) | blue;
        }
        return 0;
    }

    private static boolean near(PointData left, PointData right) {
        return Math.abs(left.getX() - right.getX()) < DEDUP_DISTANCE
                && Math.abs(left.getY() - right.getY()) < DEDUP_DISTANCE;
    }

    private static String readBadge(RawImageData frame, int[] box) {
        String best = "";
        // Badge OCR is crop-sensitive: a few extra pixels can drop the slash or
        // the leading digit, so try a tight crop before the padded retries.
        int[][] crops = {
                {2, 2, 2, 2},
                {6, 6, 6, 6},
                {18, 8, 8, 4},
                {28, 18, 10, 6}
        };
        for (int[] crop : crops) {
            String text = ocrBox(frame, box, crop[0], crop[1], crop[2], crop[3]);
            if (WarAcademyBadgeParser.maxed(text)
                    || WarAcademyBadgeParser.parse(text).filter(WarAcademyBadgeParser.Badge::incomplete).isPresent()) {
                return text;
            }
            if (best.isBlank() && !text.isBlank()) {
                best = text;
            }
        }
        return best;
    }

    private static String ocrBox(RawImageData frame, int[] box, int padLeft, int padTop, int padRight, int padBottom) {
        int left = Math.max(0, box[0] - padLeft);
        int top = Math.max(0, box[1] - padTop);
        int right = Math.min(frame.getWidth() - 1, box[2] + padRight);
        int bottom = Math.min(frame.getHeight() - 1, box[3] + padBottom);
        return ocr(frame, left, top, right, bottom);
    }

    private static String ocr(RawImageData frame, int left, int top, int right, int bottom) {
        try {
            String text = OcrEngine.recognizeText(
                    frame, new PointData(left, top), new PointData(right, bottom), BADGE_OCR);
            return text == null ? "" : text.trim();
        } catch (OcrException failure) {
            return "";
        }
    }
}
