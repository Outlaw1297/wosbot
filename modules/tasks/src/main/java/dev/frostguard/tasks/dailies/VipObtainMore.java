package dev.frostguard.tasks.dailies;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.color.GameColors;

/**
 * VIP Obtain more sells 24h, 7d, and 30d time. The 30-day Buy & Use is the
 * lowest orange button. On 2027-01-01 that button sat at about (579, 809).
 */
final class VipObtainMore {

    static final AreaData TITLE = AreaData.of(240, 118, 500, 155);
    static final AreaData BODY = AreaData.of(80, 170, 520, 250);
    static final PointData CLOSE = new PointData(662, 173);
    static final PointData FALLBACK_30D_BUY = new PointData(579, 809);

    private static final AreaData BUY_SEARCH = AreaData.of(480, 450, 680, 900);
    private static final int MIN_PIXELS = 800;
    private static final int MIN_WIDTH = 80;
    private static final int MIN_HEIGHT = 40;
    private static final int MAX_HEIGHT = 80;

    private VipObtainMore() {
    }

    static boolean mentionsObtainMore(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return false;
        }
        String text = ocrText.toLowerCase(Locale.ROOT);
        return text.contains("obtain") || text.contains("vip time");
    }

    static Optional<PointData> thirtyDayBuy(BufferedImage frame) {
        List<AreaData> buttons = buyButtons(frame);
        if (buttons.size() < 3) {
            return Optional.empty();
        }
        AreaData lowest = buttons.stream()
                .max(Comparator.comparingInt(button -> button.origin().getY()))
                .orElseThrow();
        return Optional.of(new PointData(
                (lowest.origin().getX() + lowest.extent().getX()) / 2,
                (lowest.origin().getY() + lowest.extent().getY()) / 2));
    }

    static List<AreaData> buyButtons(BufferedImage frame) {
        List<AreaData> found = new ArrayList<>();
        if (frame == null) {
            return found;
        }
        int x0 = Math.max(0, BUY_SEARCH.origin().getX());
        int y0 = Math.max(0, BUY_SEARCH.origin().getY());
        int x1 = Math.min(frame.getWidth() - 1, BUY_SEARCH.extent().getX());
        int y1 = Math.min(frame.getHeight() - 1, BUY_SEARCH.extent().getY());
        boolean[][] orange = new boolean[y1 - y0 + 1][x1 - x0 + 1];
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                orange[y - y0][x - x0] = GameColors.isGemSpendOrange(frame.getRGB(x, y))
                        || GameColors.isActionOrange(frame.getRGB(x, y));
            }
        }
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
                found.add(AreaData.of(box[0] + x0, box[1] + y0, box[2] + x0, box[3] + y0));
            }
        }
        found.sort(Comparator.comparingInt(button -> button.origin().getY()));
        return found;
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
