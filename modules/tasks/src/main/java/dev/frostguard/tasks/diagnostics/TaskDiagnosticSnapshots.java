package dev.frostguard.tasks.diagnostics;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.engine.emulator.EmulatorController;

import java.time.Instant;
import java.util.function.Supplier;

/** Captures terminal task failures to the workspace diagnostic snapshot store. */
public final class TaskDiagnosticSnapshots {

    private TaskDiagnosticSnapshots() {
    }

    public static String capture(EmulatorController emulator, String emulatorNumber, String activity, String type) {
        return capture(emulator, emulatorNumber, activity, type, (AccountDescriptor) null);
    }

    public static String capture(EmulatorController emulator, String emulatorNumber, String activity, String type,
                                 AccountDescriptor profile) {
        return capture(() -> emulator.captureScreen(emulatorNumber), activity, type, profile);
    }

    /**
     * Writes a diagnostic from an already-held frame so failure paths do not
     * pay an extra ADB screencap.
     */
    public static String capture(RawImageData frame, String activity, String type) {
        return capture(frame, activity, type, null);
    }

    public static String capture(RawImageData frame, String activity, String type, AccountDescriptor profile) {
        return capture(() -> frame, activity, type, profile);
    }

    public static String capture(EmulatorController emulator, String emulatorNumber,
            String activity, String type, RawImageData existingFrame) {
        return capture(emulator, emulatorNumber, activity, type, existingFrame, null);
    }

    public static String capture(EmulatorController emulator, String emulatorNumber,
            String activity, String type, RawImageData existingFrame, AccountDescriptor profile) {
        if (existingFrame != null) {
            return capture(existingFrame, activity, type, profile);
        }
        return capture(emulator, emulatorNumber, activity, type, profile);
    }

    static String capture(Supplier<RawImageData> takeFrame, String activity, String type) {
        return capture(takeFrame, activity, type, null, DiagnosticSnapshotStore.forCurrentWorkspace());
    }

    static String capture(Supplier<RawImageData> takeFrame, String activity, String type,
                          AccountDescriptor profile) {
        return capture(takeFrame, activity, type, profile, DiagnosticSnapshotStore.forCurrentWorkspace());
    }

    static String capture(Supplier<RawImageData> takeFrame, String activity, String type,
            DiagnosticSnapshotStore store) {
        return capture(takeFrame, activity, type, null, store);
    }

    static String capture(Supplier<RawImageData> takeFrame, String activity, String type,
            AccountDescriptor profile, DiagnosticSnapshotStore store) {
        try {
            if (!store.isEnabled()) {
                return "snapshot=disabled";
            }
            RawImageData frame = takeFrame.get();
            if (frame == null) {
                return "snapshot=unavailable; reason=no-frame";
            }
            return store.write(frame, activity, profile, type, Instant.now())
                    .map(path -> "snapshot=" + path)
                    .orElse("snapshot=unavailable; reason=write-failed");
        } catch (RuntimeException failure) {
            TaskControlSignals.rethrowControlSignal(failure);
            return "snapshot=unavailable; reason=" + failure.getClass().getSimpleName();
        }
    }
}
