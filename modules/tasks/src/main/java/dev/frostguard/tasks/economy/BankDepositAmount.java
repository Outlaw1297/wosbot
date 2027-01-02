package dev.frostguard.tasks.economy;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.convert.ImageConverter;

/**
 * The deposit dialog opens at the minimum gem amount. The circular arrow with
 * the bar, to the right of the amount field, is Max.
 */
final class BankDepositAmount {

    private static final int MIN_PIXELS = 800;
    private static final int MIN_SIZE = 36;
    private static final int MAX_SIZE = 80;

    private BankDepositAmount() {
    }

    static Optional<PointData> maxButton(RawImageData frame) {
        if (frame == null) {
            return Optional.empty();
        }
        try {
            return maxButton(ImageConverter.toBufferedImage(frame));
        } catch (RuntimeException unusableFrame) {
            return Optional.empty();
        }
    }

    static Optional<PointData> maxButton(BufferedImage frame) {
        List<PointData> buttons = amountRowButtons(frame);
        if (buttons.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(buttons.get(buttons.size() - 1));
    }

    static List<PointData> amountRowButtons(BufferedImage frame) {
        List<PointData> found = new ArrayList<>();
        if (frame == null) {
            return found;
        }
        int y0 = Math.max(0, frame.getHeight() / 2);
        int y1 = Math.min(frame.getHeight() - 1, (frame.getHeight() * 3) / 4);
        boolean[][] blue = new boolean[y1 - y0 + 1][frame.getWidth()];
        for (int y = y0; y <= y1; y++) {
            for (int x = 0; x < frame.getWidth(); x++) {
                blue[y - y0][x] = isAmountBlue(frame.getRGB(x, y));
            }
        }
        boolean[][] seen = new boolean[blue.length][blue[0].length];
        for (int y = 0; y < blue.length; y++) {
            for (int x = 0; x < blue[0].length; x++) {
                if (!blue[y][x] || seen[y][x]) {
                    continue;
                }
                int[] box = flood(blue, seen, x, y);
                int width = box[2] - box[0] + 1;
                int height = box[3] - box[1] + 1;
                if (box[4] < MIN_PIXELS || width < MIN_SIZE || height < MIN_SIZE
                        || width > MAX_SIZE || height > MAX_SIZE) {
                    continue;
                }
                found.add(new PointData((box[0] + box[2]) / 2, y0 + (box[1] + box[3]) / 2));
            }
        }
        found.sort(Comparator.comparingInt(PointData::getX));
        return found;
    }

    private static boolean isAmountBlue(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return blue > 160 && green > 70 && green < 210 && red < 140 && blue > red + 40;
    }

    private static int[] flood(boolean[][] blue, boolean[][] seen, int startX, int startY) {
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
                if (nx < 0 || ny < 0 || ny >= blue.length || nx >= blue[0].length
                        || seen[ny][nx] || !blue[ny][nx]) {
                    continue;
                }
                seen[ny][nx] = true;
                queue.add(new int[] {nx, ny});
            }
        }
        return new int[] {minX, minY, maxX, maxY, pixels};
    }
}
