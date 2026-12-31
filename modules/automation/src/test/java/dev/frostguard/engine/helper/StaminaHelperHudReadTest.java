package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.engine.service.StaminaService;

class StaminaHelperHudReadTest {

    @TempDir
    Path workspace;

    @Test
    void directHudEntryPersistsTheReadingAndCleansUpOnce() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(42);
        StaminaHelper helper = new StaminaHelper(service, 9301L, ui);

        helper.updateStaminaFromHud();

        assertEquals(List.of("open-hud", "dialog-open", "read", "cleanup"), ui.events);
        assertEquals(1, ui.dialogOpenCount);
        assertEquals(1, ui.ocrCount);
        assertEquals(5, ui.ocrAttempts);
        assertEquals(200L, ui.ocrRetryMs);
        assertEquals(1, ui.cleanupCount);
        assertEquals(42, service.findCurrentStamina(9301L).orElseThrow());
    }

    @Test
    void closedDialogTriggersBackAndRetapBeforeOcr() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(55);
        ui.openOnAttempt = 2;
        StaminaHelper helper = new StaminaHelper(service, 9305L, ui);

        helper.updateStaminaFromHud();

        assertEquals(List.of(
                "open-hud", "dialog-closed", "cleanup",
                "open-hud", "dialog-open", "read", "cleanup"), ui.events);
        assertEquals(2, ui.dialogOpenCount);
        assertEquals(2, ui.cleanupCount);
        assertEquals(55, service.findCurrentStamina(9305L).orElseThrow());
    }

    @Test
    void exhaustedOcrCapturesStaminaFailureBeforeOneCleanup() throws IOException {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(null);
        SnapshotStaminaHelper helper = new SnapshotStaminaHelper(service, 9302L, ui, workspace);

        helper.updateStaminaFromHud();

        assertTrue(service.findCurrentStamina(9302L).isEmpty());
        assertEquals(List.of("open-hud", "dialog-open", "read", "snapshot", "cleanup"), ui.events);
        assertEquals(1, ui.cleanupCount);
        assertEquals(1, helper.captureCount);
        assertTrue(helper.snapshotResult.startsWith("snapshot=logs/snapshot/stamina/test-9302/"),
                helper.snapshotResult);
        Path captures = workspace.resolve("logs/snapshot/stamina/test-9302");
        try (var files = Files.list(captures)) {
            List<Path> saved = files.toList();
            assertEquals(1, saved.size());
            assertTrue(saved.getFirst().getFileName().toString().endsWith("-ocr-failed.png"));
        }
    }

    @Test
    void disabledDiagnosticsDoNotCaptureOrWriteAFile() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(null);
        SnapshotStaminaHelper helper = new SnapshotStaminaHelper(service, 9303L, ui, workspace);
        helper.snapshotsEnabled = false;

        helper.updateStaminaFromHud();

        assertTrue(service.findCurrentStamina(9303L).isEmpty());
        assertEquals(List.of("open-hud", "dialog-open", "read", "cleanup"), ui.events);
        assertEquals(0, helper.captureCount);
        assertEquals(1, ui.cleanupCount);
        assertEquals("snapshot=disabled", helper.snapshotResult);
        assertTrue(Files.notExists(workspace.resolve("logs/snapshot/stamina")));
    }

    @Test
    void readExceptionLeavesStaminaUnknownAndStillCleansUp() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(null);
        ui.failRead = true;
        StaminaHelper helper = new StaminaHelper(service, 9304L, ui);

        helper.updateStaminaFromHud();

        assertTrue(service.findCurrentStamina(9304L).isEmpty());
        assertEquals(List.of("open-hud", "dialog-open", "read", "cleanup"), ui.events);
        assertEquals(1, ui.cleanupCount);
    }

    @Test
    void dismissesWelcomeBackBeforeOpeningTheHud() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(60);
        ui.welcomeBack = true;
        StaminaHelper helper = new StaminaHelper(service, 9306L, ui);

        helper.updateStaminaFromHud();

        assertEquals(List.of("confirm-welcome-back", "open-hud", "dialog-open", "read", "cleanup"), ui.events);
        assertEquals(60, service.findCurrentStamina(9306L).orElseThrow());
    }

    @Test
    void reopensTheHudAfterALateWelcomeBackCoversIt() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(70);
        ui.welcomeBackOnFirstOpen = true;
        StaminaHelper helper = new StaminaHelper(service, 9307L, ui);

        helper.updateStaminaFromHud();

        assertEquals(List.of("open-hud", "dialog-open", "confirm-welcome-back", "dialog-closed",
                "open-hud", "dialog-open", "read", "cleanup"), ui.events);
        assertEquals(70, service.findCurrentStamina(9307L).orElseThrow());
    }

    @Test
    void retriesOnceWhenWelcomeBackAppearsDuringTheRead() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(80);
        ui.welcomeBackOnFirstRead = true;
        StaminaHelper helper = new StaminaHelper(service, 9308L, ui);

        helper.updateStaminaFromHud();

        assertEquals(List.of("open-hud", "dialog-open", "read", "confirm-welcome-back", "dialog-closed",
                "open-hud", "dialog-open", "read", "cleanup"), ui.events);
        assertEquals(80, service.findCurrentStamina(9308L).orElseThrow());
    }

    @Test
    void retapsAnIgnoredHudTapWithoutPressingBack() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(90);
        ui.mapBehind = true;
        ui.openOnAttempt = 2;
        StaminaHelper helper = new NoWaitStaminaHelper(service, 9309L, ui);

        helper.updateStaminaFromHud();

        assertEquals(List.of("open-hud", "dialog-closed", "dialog-closed",
                "open-hud", "dialog-open", "read", "cleanup"), ui.events);
        assertEquals(90, service.findCurrentStamina(9309L).orElseThrow());
    }

    @Test
    void leavesTheMapAloneWhenTheHudNeverOpens() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(95);
        ui.mapBehind = true;
        ui.openOnAttempt = Integer.MAX_VALUE;
        SnapshotStaminaHelper helper = new SnapshotStaminaHelper(service, 9310L, ui, workspace);

        helper.updateStaminaFromHud();

        assertEquals(4, ui.dialogOpenCount);
        assertEquals(0, ui.ocrCount);
        assertEquals(0, ui.cleanupCount);
        assertEquals(1, helper.captureCount);
        assertTrue(service.findCurrentStamina(9310L).isEmpty());
    }

    @Test
    void reopensADialogThatClosedDuringTheRead() {
        StaminaService service = StaminaService.getServices();
        RecordingHudUi ui = new RecordingHudUi(85);
        ui.mapBehind = true;
        ui.closeOnFirstRead = true;
        StaminaHelper helper = new NoWaitStaminaHelper(service, 9311L, ui);

        helper.updateStaminaFromHud();

        assertEquals(List.of("open-hud", "dialog-open", "read", "dialog-closed",
                "open-hud", "dialog-open", "read", "cleanup"), ui.events);
        assertEquals(85, service.findCurrentStamina(9311L).orElseThrow());
    }

    private static final class NoWaitStaminaHelper extends StaminaHelper {
        private NoWaitStaminaHelper(StaminaService persistence, Long accountKey, RecordingHudUi ui) {
            super(persistence, accountKey, ui);
        }

        @Override
        void pause(long ms) {
        }
    }

    private static final class RecordingHudUi implements StaminaHelper.HudStaminaUi {
        private boolean mapBehind;
        private boolean closeOnFirstRead;
        private boolean welcomeBack;
        private boolean welcomeBackOnFirstOpen;
        private boolean welcomeBackOnFirstRead;
        private boolean hudBlocked;
        private final Integer reading;
        private boolean failRead;
        private int openOnAttempt = 1;
        private final List<String> events = new ArrayList<>();
        private int dialogOpenCount;
        private int ocrCount;
        private int ocrAttempts;
        private long ocrRetryMs;
        private int cleanupCount;

        private RecordingHudUi(Integer reading) {
            this.reading = reading;
        }

        @Override
        public void openStaminaDialog(int settleMs) {
            events.add("open-hud");
            dialogOpenCount++;
            hudBlocked = welcomeBack || (welcomeBackOnFirstOpen && dialogOpenCount == 1);
            welcomeBack = hudBlocked;
        }

        @Override
        public boolean dismissWelcomeBack(boolean reuseFrame) {
            if (!welcomeBack) {
                return false;
            }
            events.add("confirm-welcome-back");
            welcomeBack = false;
            return true;
        }

        @Override
        public boolean isStaminaDialogOpen() {
            boolean open = welcomeBack || (!hudBlocked && dialogOpenCount >= openOnAttempt);
            events.add(open ? "dialog-open" : "dialog-closed");
            return open;
        }

        @Override
        public Integer readStamina(int attempts, long retryMs) {
            events.add("read");
            ocrCount++;
            ocrAttempts = attempts;
            ocrRetryMs = retryMs;
            if (failRead) {
                throw new IllegalStateException("simulated OCR failure");
            }
            if (closeOnFirstRead && ocrCount == 1) {
                openOnAttempt = dialogOpenCount + 1;
                return null;
            }
            if (welcomeBackOnFirstRead && ocrCount == 1) {
                welcomeBack = true;
                hudBlocked = true;
            }
            return welcomeBack || hudBlocked ? null : reading;
        }

        @Override
        public boolean onUncoveredMap() {
            return mapBehind && dialogOpenCount < openOnAttempt;
        }

        @Override
        public void cleanup() {
            events.add("cleanup");
            cleanupCount++;
        }
    }

    private static final class SnapshotStaminaHelper extends StaminaHelper {
        private final RecordingHudUi ui;
        private final DiagnosticSnapshotStore snapshots;
        private boolean snapshotsEnabled = true;
        private int captureCount;
        private String snapshotResult;

        private SnapshotStaminaHelper(StaminaService persistence, Long accountKey,
                                      RecordingHudUi ui, Path workspace) {
            super(persistence, accountKey, ui);
            this.ui = ui;
            this.snapshots = new DiagnosticSnapshotStore(workspace);
        }

        @Override
        void pause(long ms) {
        }

        @Override
        RawImageData captureStaminaDiagnosticFrame() {
            captureCount++;
            ui.events.add("snapshot");
            return RawImageData.capture(new byte[2 * 2 * 4], 2, 2, 32);
        }

        @Override
        DiagnosticSnapshotStore diagnosticSnapshotStore() {
            return snapshots;
        }

        @Override
        boolean diagnosticSnapshotsEnabled() {
            return snapshotsEnabled;
        }

        @Override
        String retainStaminaOcrFailureSnapshot() {
            snapshotResult = super.retainStaminaOcrFailureSnapshot();
            return snapshotResult;
        }
    }
}
