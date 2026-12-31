package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.SidebarRowLookup.Status;
import dev.frostguard.vision.ocr.OcrEngine;

class TundraTrekRoutineTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 11, 25, 59);
    private static final LocalDateTime NEXT_REFRESH = LocalDateTime.of(2026, 12, 28, 20, 0, 5);

    @Test
    void absentRowWaitsForTheNextSupplyRefreshWithoutWarning() {
        Probe routine = new Probe(Status.DESTINATION_ABSENT);

        routine.execute();

        assertEquals(NEXT_REFRESH, routine.next);
        assertEquals(List.of("find", "close"), routine.steps);
        assertTrue(routine.warnings.isEmpty());
    }

    @Test
    void supplyRefreshFollowsTheUtcWindowsInLocalTime() {
        ZoneId zone = ZoneOffset.ofHours(-7);

        assertEquals(LocalDateTime.of(2026, 12, 28, 1, 0, 5),
                TundraTrekSchedule.nextSupplyRefresh(LocalDateTime.of(2026, 12, 28, 0, 30), zone));
        assertEquals(LocalDateTime.of(2026, 12, 28, 13, 0, 5),
                TundraTrekSchedule.nextSupplyRefresh(LocalDateTime.of(2026, 12, 28, 1, 0), zone));
        assertEquals(LocalDateTime.of(2026, 12, 29, 1, 0, 5),
                TundraTrekSchedule.nextSupplyRefresh(LocalDateTime.of(2026, 12, 28, 18, 0), zone));
    }

    @Test
    void readsTheNextSupplyCountdownFromTheClaimPanel() throws Exception {
        RawImageData frame = frame("supplies-next-timer-20261228.png");

        String timer = ocr(frame, CommonGameAreas.TREK_SUPPLIES_TIMER_OCR_AREA, TundraTrekRoutine.TIMER_TEXT);
        String label = ocr(frame, CommonGameAreas.TREK_SUPPLIES_NEXT_LABEL_OCR_AREA, TundraTrekRoutine.LABEL_TEXT);

        assertEquals(Duration.ofHours(8).plusMinutes(34).plusSeconds(4),
                TundraTrekSchedule.supplyCountdown(timer), timer);
        assertTrue(TundraTrekRoutine.showsNextSupply(label), label);
    }

    @Test
    void findsNoSupplyCountdownOnTheMap() throws Exception {
        RawImageData frame = frame("supplies-still-on-map-20261229.png");

        String timer = ocr(frame, CommonGameAreas.TREK_SUPPLIES_TIMER_OCR_AREA, TundraTrekRoutine.TIMER_TEXT);
        String label = ocr(frame, CommonGameAreas.TREK_SUPPLIES_NEXT_LABEL_OCR_AREA, TundraTrekRoutine.LABEL_TEXT);

        assertNull(TundraTrekSchedule.supplyCountdown(timer), timer);
        assertFalse(TundraTrekRoutine.showsNextSupply(label), label);
    }

    @Test
    void rejectsCountdownsLongerThanOneSupplyWindow() {
        assertNull(TundraTrekSchedule.supplyCountdown("48:34:04"));
        assertNull(TundraTrekSchedule.supplyCountdown("00:00:00"));
    }

    @Test
    void claimsAndSchedulesTheReadCountdown() {
        Probe routine = new Probe(Status.FOUND);
        routine.claimable = true;
        routine.countdown = Duration.ofHours(8);

        routine.execute();

        assertEquals(NOW.plusHours(8), routine.next);
        assertEquals(List.of("find", "open", "panel", "claim"), routine.steps);
        assertTrue(routine.warnings.isEmpty());
    }

    @Test
    void reopensTheRowOnceWhenTheMapIsStillShown() {
        Probe routine = new Probe(Status.FOUND, Status.FOUND);
        routine.mapChecks.addAll(List.of(true, true, false));
        routine.claimable = true;
        routine.countdown = Duration.ofHours(8);

        routine.execute();

        assertEquals(List.of("find", "open", "find", "open", "panel", "claim"), routine.steps);
        assertEquals(NOW.plusHours(8), routine.next);
        assertTrue(routine.warnings.isEmpty());
    }

    @Test
    void neverTapsTheSupplyCounterOnTheMapAndRetriesSoon() {
        Probe routine = new Probe(Status.FOUND, Status.FOUND);
        routine.mapChecks.addAll(List.of(true, true, true, true));

        routine.execute();

        assertEquals(List.of("find", "open", "find", "open", "snapshot:supplies-open-failed"), routine.steps);
        assertEquals(NOW.plusMinutes(10), routine.next);
        assertEquals(1, routine.warnings.size());
    }

    @Test
    void unavailableSidebarRetriesSoon() {
        Probe routine = new Probe(Status.SIDEBAR_UNAVAILABLE);

        routine.execute();

        assertEquals(NOW.plusMinutes(10), routine.next);
        assertEquals(1, routine.warnings.size());
    }

    @Test
    void unreadableCountdownBesideNextSupplyUsesTheRefreshFallback() {
        Probe routine = new Probe(Status.FOUND);
        routine.claimable = true;
        routine.label = "Next Supply .";

        routine.execute();

        assertEquals(NEXT_REFRESH, routine.next);
        assertTrue(routine.warnings.get(0).contains("fallback"));
    }

    @Test
    void unknownTimerWithoutNextSupplyRetriesInFiveMinutes() {
        Probe routine = new Probe(Status.FOUND);

        routine.execute();

        assertEquals(NOW.plusMinutes(5), routine.next);
        assertTrue(routine.warnings.get(0).contains("unknown"));
    }

    private static String ocr(RawImageData frame, AreaData area, OcrSettingsData settings) throws Exception {
        return OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
    }

    private static RawImageData frame(String fixture) throws Exception {
        BufferedImage image;
        try (InputStream in = Objects.requireNonNull(
                TundraTrekRoutineTest.class.getResourceAsStream("/tundra/" + fixture))) {
            image = ImageIO.read(in);
        }
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] rgba = new byte[width * height * 4];
        int offset = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) (rgb >> 16);
                rgba[offset++] = (byte) (rgb >> 8);
                rgba[offset++] = (byte) rgb;
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, width, height, 32);
    }

    private static final class Probe extends TundraTrekRoutine {
        private final Deque<Status> rows = new ArrayDeque<>();
        private final Deque<Boolean> mapChecks = new ArrayDeque<>();
        private final List<String> steps = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private boolean claimable;
        private boolean panelOpen;
        private Duration countdown;
        private String label;
        private LocalDateTime next;

        private Probe(Status... rows) {
            super(new AccountDescriptor(1L, "TrekTest", "1", true, 1L, 30L), TpDailyTaskEnum.TREK_SUPPLIES);
            this.rows.addAll(List.of(rows));
        }

        @Override
        Status findSupplyRow() {
            steps.add("find");
            return rows.removeFirst();
        }

        @Override
        boolean openSupplyRow() {
            steps.add("open");
            return true;
        }

        @Override
        void closeSidebar() {
            steps.add("close");
        }

        @Override
        ImageSearchResultData locateClaimButton() {
            return panelOpen && claimable ? ImageSearchResultData.hit(575, 604, 95) : ImageSearchResultData.miss();
        }

        @Override
        boolean isMapVisible() {
            return !mapChecks.isEmpty() && mapChecks.removeFirst();
        }

        @Override
        void openSupplyPanel() {
            steps.add("panel");
            panelOpen = true;
        }

        @Override
        void claim(ImageSearchResultData button) {
            steps.add("claim");
            claimable = false;
        }

        @Override
        void settle(long millis) {
        }

        @Override
        Duration readCountdown(AreaData area, OcrSettingsData settings) {
            return countdown;
        }

        @Override
        String readNextSupplyLabel() {
            return label;
        }

        @Override
        String captureSnapshot(String type) {
            steps.add("snapshot:" + type);
            return "snapshot=test";
        }

        @Override
        LocalDateTime now() {
            return NOW;
        }

        @Override
        ZoneId zone() {
            return ZoneOffset.UTC;
        }

        @Override
        public void reschedule(LocalDateTime nextExecutionTime) {
            next = nextExecutionTime;
        }

        @Override
        public void logInfo(String message) {
        }

        @Override
        public void logDebug(String message) {
        }

        @Override
        public void logWarning(String message) {
            warnings.add(message);
        }
    }
}
