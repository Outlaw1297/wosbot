package dev.frostguard.app.shared;

import dev.frostguard.api.runtime.WorkspacePaths;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and resolves workspace diagnostic snapshot paths for console and
 * notification UI. Paths must match the Action Required evidence allowlist.
 */
public final class DiagnosticSnapshotLinks {

    private static final Pattern SNAPSHOT_PATH = Pattern.compile(
            "logs/snapshot/(?:[a-z0-9]+/)?\\d{8}T\\d{6}\\.\\d{3}Z-[a-z0-9]+(?:-[a-z0-9]+)*\\.png");

    private DiagnosticSnapshotLinks() {
    }

    /** Relative snapshot path from a bare path or a message containing {@code snapshot=...}. */
    public static Optional<String> extractRelativePath(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String normalized = text.trim().replace('\\', '/');
        Matcher matcher = SNAPSHOT_PATH.matcher(normalized);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(matcher.group());
    }

    /** Existing PNG under the given workspace root, or empty when missing/invalid. */
    public static Optional<Path> resolveExisting(WorkspacePaths workspace, String textOrPath) {
        if (workspace == null) {
            return Optional.empty();
        }
        return extractRelativePath(textOrPath)
                .map(relative -> workspace.root().resolve(relative).normalize())
                .filter(path -> path.startsWith(workspace.root().normalize()))
                .filter(Files::isRegularFile);
    }
}
