package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;

class LabyrinthOverviewTest {

    @Test
    void tapsTheActivePurpleNameplateOnTheOverview() throws IOException {
        PointData dungeon = LabyrinthOverview.activeDungeon(overview());

        assertTrue(dungeon.getX() >= 450 && dungeon.getX() <= 475, "x=" + dungeon.getX());
        assertTrue(dungeon.getY() >= 320 && dungeon.getY() <= 350, "y=" + dungeon.getY());
        assertNull(LabyrinthOverview.raidRewardClaim(overview()));
    }

    @Test
    void findsTheGaiaHeartNameplateAboveTheRewardRow() throws IOException {
        java.util.List<PointData> open = LabyrinthOverview.openDungeons(
                fixture("/labyrinth/labyrinth-overview-gaia-heart-20261227.png"));

        assertTrue(open.size() == 1, "open=" + open);
        assertTrue(open.get(0).getX() >= 285 && open.get(0).getX() <= 320, "x=" + open.get(0).getX());
        assertTrue(open.get(0).getY() >= 1050 && open.get(0).getY() <= 1080, "y=" + open.get(0).getY());
    }

    @Test
    void everyOpenNameplateIsAChallengeTarget() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 80, 280, 250, 340, 120, 73, 233);
        fill(frame, 400, 520, 580, 580, 120, 73, 233);

        java.util.List<dev.frostguard.api.domain.PointData> open = LabyrinthOverview.openDungeons(frame);

        assertTrue(open.size() == 2, "count=" + open.size());
        assertTrue(open.get(0).getY() < open.get(1).getY());
    }

    @Test
    void claimIgnoresTheStageRaidButtonAtTheBottom() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 160, 820, 420, 890, 37, 183, 85);
        fill(frame, 160, 1160, 420, 1230, 40, 181, 85);

        PointData claim = LabyrinthOverview.raidRewardClaim(frame);

        assertTrue(claim.getY() >= 820 && claim.getY() <= 890, "y=" + claim.getY());
    }

    private static BufferedImage overview() throws IOException {
        return fixture("/labyrinth/labyrinth-overview-20261109.png");
    }

    private static BufferedImage fixture(String path) throws IOException {
        try (InputStream stream = LabyrinthOverviewTest.class.getResourceAsStream(path)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing labyrinth overview fixture"));
        }
    }

    private static void fill(BufferedImage frame, int x0, int y0, int x1, int y1,
            int red, int green, int blue) {
        int rgb = (red << 16) | (green << 8) | blue;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                frame.setRGB(x, y, rgb);
            }
        }
    }
}
