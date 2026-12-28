package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.tasks.alliance.MobilizationScreen.Side;
import dev.frostguard.vision.convert.GameTimeUtils;

class MobilizationScreenTest {

    private static final PointData LEFT_200 = new PointData(85, 634);
    private static final PointData RIGHT_200 = new PointData(404, 634);
    private static final PointData LEFT_120 = new PointData(83, 632);
    private static final PointData RIGHT_120 = new PointData(402, 632);

    @BeforeAll
    static void createTestWorkspace() throws IOException {
        Files.createDirectories(WorkspacePaths.current().root());
    }

    @Test
    void readsPointsWithoutTurningThePlusIntoALeadingOne() throws IOException {
        assertEquals(320, MobilizationScreen.points(frame("rally-320-20261222"), LEFT_200));
        assertEquals(650, MobilizationScreen.points(frame("points-650-20261222"), RIGHT_120));
        RawImageData thousands = frame("points-1360-20261225");
        assertEquals(1360, MobilizationScreen.points(thousands, RIGHT_200));
        assertEquals(330, MobilizationScreen.points(thousands, LEFT_120));
    }

    @Test
    void acceptsOnlyAPlusPrefixedPointsLabel() {
        assertEquals(330, MobilizationScreen.parsePoints("2+330"));
        assertEquals(1360, MobilizationScreen.parsePoints("+1,360"));
        assertEquals(-1, MobilizationScreen.parsePoints("1320"));
        assertEquals(-1, MobilizationScreen.parsePoints("Mission overdue"));
        assertEquals(-1, MobilizationScreen.parsePoints(null));
    }

    @Test
    void recognizesAnOverdueMission() throws IOException {
        RawImageData overdue = frame("overdue-20261226");
        assertEquals(-1, MobilizationScreen.points(overdue, LEFT_200));
        assertTrue(MobilizationScreen.isOverdue(overdue, LEFT_200));
        assertFalse(MobilizationScreen.isOverdue(overdue, RIGHT_120));
        assertFalse(MobilizationScreen.isOverdue(frame("running-20261225"), LEFT_120));
    }

    @Test
    void leavesAnOverdueMissionAndContinuesWithTheOtherSlot() throws IOException {
        FrameRoutine routine = new FrameRoutine(frame("overdue-20261226"));

        AllianceMobilizationRoutine.TaskPassResult result =
                routine.handleIndividualTask(LEFT_200, true, false, 800, Integer.MAX_VALUE, "200%");

        assertFalse(result.shouldStopProcessing());
        assertTrue(result.missionFound());
        assertTrue(result.onlyRunningMission());
        assertEquals(Integer.MAX_VALUE, result.shortestCooldown());
        assertNull(routine.scheduledAt);
        assertTrue(routine.taps.isEmpty());
        assertTrue(routine.snapshots.isEmpty());
    }

    @Test
    void retriesSoonWithoutActingWhenPointsStayUnknown() throws IOException {
        FrameRoutine routine = new FrameRoutine(frame("running-20261225"));
        LocalDateTime before = LocalDateTime.now();

        AllianceMobilizationRoutine.TaskPassResult result =
                routine.handleIndividualTask(LEFT_120, true, false, 520, Integer.MAX_VALUE, "120%");

        assertTrue(result.shouldStopProcessing());
        assertTrue(routine.taps.isEmpty());
        assertEquals(List.of("points-ocr"), routine.snapshots);
        assertFalse(routine.scheduledAt.isBefore(before.plusMinutes(5)));
        assertTrue(routine.scheduledAt.isBefore(LocalDateTime.now().plusMinutes(6)));
    }

    @Test
    void readsSlotCooldownsInEveryLayout() throws IOException {
        RawImageData refreshNow = frame("cooldown-refresh-now-20261222");
        assertEquals(100, MobilizationScreen.cooldown(refreshNow, Side.LEFT));
        assertEquals(0, MobilizationScreen.cooldown(refreshNow, Side.RIGHT));

        RawImageData expertLayout = frame("cooldown-expert-layout-20261222");
        assertEquals(101, MobilizationScreen.cooldown(expertLayout, Side.RIGHT));
        assertEquals(0, MobilizationScreen.cooldown(expertLayout, Side.LEFT));

        RawImageData daily = frame("cooldown-daily-20261225");
        assertEquals(3 * 3600 + 40 * 60 + 39, MobilizationScreen.cooldown(daily, Side.LEFT));
        assertEquals(3 * 3600 + 40 * 60 + 39, MobilizationScreen.cooldown(daily, Side.RIGHT));
    }

    @Test
    void findsNoCooldownOnOccupiedSlots() throws IOException {
        for (String name : List.of("overdue-20261226", "running-20261225", "points-1360-20261225")) {
            RawImageData frame = frame(name);
            assertEquals(0, MobilizationScreen.cooldown(frame, Side.LEFT), name);
            assertEquals(0, MobilizationScreen.cooldown(frame, Side.RIGHT), name);
        }
        assertEquals(-1, MobilizationScreen.parseCountdown("00:0141"));
        assertEquals(-1, MobilizationScreen.parseCountdown("00:61:00"));
        assertTrue(AllianceMobilizationRoutine.isRefreshCooldown(298));
        assertFalse(AllianceMobilizationRoutine.isRefreshCooldown(0));
        assertFalse(AllianceMobilizationRoutine.isRefreshCooldown(3600));
    }

    @Test
    void waitsUntilTheRankingsDisplayEnds() throws IOException {
        MobilizationScreen.RankingsDisplay rankings = MobilizationScreen.rankingsDisplay(frame("rankings-display-20261227"));
        assertNotNull(rankings);
        assertEquals(57 * 60 + 21, rankings.secondsLeft());
        assertNull(MobilizationScreen.rankingsDisplay(frame("unrecognized-200-train-troops-120-20261221")));

        FrameRoutine routine = new FrameRoutine(null);
        LocalDateTime now = LocalDateTime.of(2026, 12, 27, 16, 0);
        routine.waitOutRankingsDisplay(rankings, now);
        assertEquals(now.plusSeconds(57 * 60 + 26), routine.scheduledAt);
    }

    @Test
    void namesTheDailyResetFallbackWhenTheRankingsTimerIsUnread() {
        FrameRoutine routine = new FrameRoutine(null);
        routine.waitOutRankingsDisplay(new MobilizationScreen.RankingsDisplay(-1), LocalDateTime.now());

        assertEquals(GameTimeUtils.dailyResetTime(), routine.scheduledAt);
        assertTrue(routine.info.contains("fallback"), routine.info);
    }

    private static RawImageData frame(String name) throws IOException {
        String path = "/alliance/mobilization-" + name + ".png";
        try (InputStream stream = MobilizationScreenTest.class.getResourceAsStream(path)) {
            BufferedImage image = ImageIO.read(Objects.requireNonNull(stream, path));
            byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
            int offset = 0;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int rgb = image.getRGB(x, y);
                    rgba[offset++] = (byte) ((rgb >> 16) & 0xFF);
                    rgba[offset++] = (byte) ((rgb >> 8) & 0xFF);
                    rgba[offset++] = (byte) (rgb & 0xFF);
                    rgba[offset++] = (byte) 0xFF;
                }
            }
            return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
        }
    }

    private static final class FrameRoutine extends AllianceMobilizationRoutine {
        private final RawImageData frame;
        private final List<PointData> taps = new ArrayList<>();
        private final List<String> snapshots = new ArrayList<>();
        private LocalDateTime scheduledAt;
        private String info;

        private FrameRoutine(RawImageData frame) {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L), TpDailyTaskEnum.ALLIANCE_MOBILIZATION);
            this.frame = frame;
        }

        @Override
        RawImageData boardFrame() {
            return frame;
        }

        @Override
        protected String diagnosticSnapshot(String type) {
            snapshots.add(type);
            return "snapshot=test";
        }

        @Override
        public void reschedule(LocalDateTime rescheduledTime) {
            scheduledAt = rescheduledTime;
        }

        @Override
        public void tapNear(PointData point) {
            taps.add(point);
        }

        @Override
        protected void sleepTask(long millis) {
        }

        @Override
        public void logInfo(String message) {
            info = message;
        }

        @Override
        public void logWarning(String message) {
        }
    }
}
