package dev.frostguard.engine.error;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Tips dialog: account is active on another device. Do not tap Reconnect.
 * The queue reschedules work and may leave every profile on the emulator alone.
 */
public class LoggedInElsewhereException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final LocalDateTime retryAt;
    private final boolean leaveEmulatorAlone;
    private final String evidencePath;

    public LoggedInElsewhereException(String message, LocalDateTime retryAt, boolean leaveEmulatorAlone) {
        this(message, retryAt, leaveEmulatorAlone, "");
    }

    public LoggedInElsewhereException(
            String message,
            LocalDateTime retryAt,
            boolean leaveEmulatorAlone,
            String evidencePath) {
        super(message);
        this.retryAt = Objects.requireNonNull(retryAt, "retryAt");
        this.leaveEmulatorAlone = leaveEmulatorAlone;
        this.evidencePath = evidencePath == null ? "" : evidencePath.trim();
    }

    public LocalDateTime getRetryAt() {
        return retryAt;
    }

    public boolean leaveEmulatorAlone() {
        return leaveEmulatorAlone;
    }

    public String getEvidencePath() {
        return evidencePath;
    }

    public LoggedInElsewhereException withEvidencePath(String path) {
        LoggedInElsewhereException copy = new LoggedInElsewhereException(
                getMessage(), retryAt, leaveEmulatorAlone, path);
        copy.setStackTrace(getStackTrace());
        return copy;
    }
}
