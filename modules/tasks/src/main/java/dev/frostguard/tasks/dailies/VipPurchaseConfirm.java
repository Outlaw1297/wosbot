package dev.frostguard.tasks.dailies;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Optional;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.color.GameColors;

/**
 * VIP 30-day Buy &amp; Use raises a centered Purchase confirm. On 2027-01-01 the
 * gem button sat at about (360, 790). "Confirm to spend" is on the light panel
 * around y=560-620; the checkbox sits lower and is not the spend line.
 */
final class VipPurchaseConfirm {

    static final AreaData TITLE = AreaData.of(180, 500, 540, 560);
    static final AreaData BODY = AreaData.of(140, 550, 580, 630);
    static final PointData FALLBACK_CONFIRM = new PointData(360, 790);

    private static final AreaData BUTTON_SEARCH = AreaData.of(180, 730, 540, 860);
    private static final int MIN_PIXELS = 2_000;
    private static final int MIN_WIDTH = 140;
    private static final int MIN_HEIGHT = 40;
    private static final int MAX_HEIGHT = 90;

    private VipPurchaseConfirm() {
    }

    static boolean mentionsConfirm(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return false;
        }
        String text = ocrText.toLowerCase(Locale.ROOT);
        return text.contains("purchase")
                || text.contains("confirm")
                || text.contains("spend");
    }

    static Optional<PointData> confirmTap(BufferedImage frame) {
        return gemButton(frame).map(button -> new PointData(
                (button.origin().getX() + button.extent().getX()) / 2,
                (button.origin().getY() + button.extent().getY()) / 2));
    }

    static Optional<AreaData> gemButton(BufferedImage frame) {
        if (frame == null) {
            return Optional.empty();
        }
        int x0 = Math.max(0, BUTTON_SEARCH.origin().getX());
        int y0 = Math.max(0, BUTTON_SEARCH.origin().getY());
        int x1 = Math.min(frame.getWidth() - 1, BUTTON_SEARCH.extent().getX());
        int y1 = Math.min(frame.getHeight() - 1, BUTTON_SEARCH.extent().getY());
        boolean[][] orange = new boolean[y1 - y0 + 1][x1 - x0 + 1];
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                orange[y - y0][x - x0] = GameColors.isGemSpendOrange(frame.getRGB(x, y))
                        || GameColors.isActionOrange(frame.getRGB(x, y));
            }
        }
        AreaData best = null;
        int bestPixels = 0;
        boolean[][] seen = new boolean[orange.length][orange[0].length];
        for (int y = 0; y < orange.length; y++) {
            for (int x = 0; x < orange[0].length; x++) {
                if (!orange[y][x] || seen[y][x]) {
                    continue;
                }
                int[] box = flood(orange, seen, x, y);
                int width = box[2] - box[0];
                int height = box[3] - box[1];
                if (box[4] < MIN_PIXELS || width < MIN_WIDTH || height < MIN_HEIGHT || height > MAX_HEIGHT) {
                    continue;
                }
                if (box[4] > bestPixels) {
                    bestPixels = box[4];
                    best = AreaData.of(box[0] + x0, box[1] + y0, box[2] + x0, box[3] + y0);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static int[] flood(boolean[][] orange, boolean[][] seen, int startX, int startY) {
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[] {startX, startY});
        seen[startY][startX] = true;
        int minX = startX;
        int minY = startY;
        int maxX = startX;
        int maxY = startY;
        int pixels = 0;
        while (!queue.isEmpty()) {
            int[] point = queue.removeFirst();
            pixels++;
            minX = Math.min(minX, point[0]);
            minY = Math.min(minY, point[1]);
            maxX = Math.max(maxX, point[0]);
            maxY = Math.max(maxY, point[1]);
            for (int[] step : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = point[0] + step[0];
                int ny = point[1] + step[1];
                if (nx < 0 || ny < 0 || ny >= orange.length || nx >= orange[0].length
                        || seen[ny][nx] || !orange[ny][nx]) {
                    continue;
                }
                seen[ny][nx] = true;
                queue.add(new int[] {nx, ny});
            }
        }
        return new int[] {minX, minY, maxX, maxY, pixels};
    }
}
