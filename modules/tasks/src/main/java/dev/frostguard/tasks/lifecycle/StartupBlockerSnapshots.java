package dev.frostguard.tasks.lifecycle;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.vision.convert.ImageConverter;

import java.time.Instant;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Retains one screen only when Initialize declares a terminal blocker.
 * Passive checks and recovered startup states must not call {@link #retain}.
 */
final class StartupBlockerSnapshots {

    static final String ACTIVITY = "initialize";
    /** Guide steps have their own activity, so they never push out a terminal blocker. */
    static final String ACTIVITY_GUIDE = "startup-guide";
    static final String TYPE_GUIDE_STEP = "guide-step";
    static final String TYPE_INITIALIZE_BLOCKED = "initialize-blocked";
    static final String TYPE_LOGGED_IN_ELSEWHERE = "logged-in-elsewhere";
    static final String TYPE_PLAY_STORE_REDIRECT = "play-store-redirect";
    static final String TYPE_RESOURCE_DOWNLOAD_TIMEOUT = "resource-download-timeout";
    static final String TYPE_UPDATE_FOLLOW_UP = "update-follow-up";

    private StartupBlockerSnapshots() {
    }

    static Retention retain(
            DiagnosticSnapshotStore store,
            RawImageData decisionFrame,
            Supplier<RawImageData> freshCapture,
            String type,
            Instant capturedAt) {
        return retain(store, decisionFrame, freshCapture, type, capturedAt, null);
    }

    static Retention retain(
            DiagnosticSnapshotStore store,
            RawImageData decisionFrame,
            Supplier<RawImageData> freshCapture,
            String type,
            Instant capturedAt,
            AccountDescriptor profile) {
        if (!store.isEnabled()) {
            return Retention.disabled();
        }
        RawImageData frame = usable(decisionFrame) ? decisionFrame : null;
        String basis = "decision-frame";
        if (frame == null) {
            basis = "best-effort-fresh-capture";
            try {
                frame = freshCapture == null ? null : freshCapture.get();
            } catch (RuntimeException failure) {
                return Retention.captureFailed();
            }
            if (!usable(frame)) {
                return Retention.captureFailed();
            }
        }
        try {
            Optional<String> relativePath = store.write(frame, ACTIVITY, profile, type, capturedAt);
            if (relativePath.isEmpty()) {
                return Retention.writeFailed();
            }
            return new Retention(relativePath.get(), basis);
        } catch (RuntimeException failure) {
            return Retention.writeFailed();
        }
    }

    static boolean usable(RawImageData frame) {
        if (frame == null) {
            return false;
        }
        try {
            ImageConverter.toBufferedImage(frame);
            return true;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    record Retention(String relativePath, String basis) {
        static Retention disabled() {
            return new Retention("", "disabled");
        }

        static Retention captureFailed() {
            return new Retention("", "capture-failed");
        }

        static Retention writeFailed() {
            return new Retention("", "write-failed");
        }

        boolean saved() {
            return relativePath != null && !relativePath.isBlank();
        }

        String logToken() {
            return saved() ? relativePath : "unavailable";
        }
    }
}
