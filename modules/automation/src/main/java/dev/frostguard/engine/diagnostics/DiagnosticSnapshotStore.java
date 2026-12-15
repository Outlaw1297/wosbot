package dev.frostguard.engine.diagnostics;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.vision.convert.ImageConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Writes local diagnostic PNGs under {@code logs/snapshot/<task>/<profile>/}.
 * Task directories group by routine; profile directories show whether a failure is
 * account-specific or system-wide. Filenames carry a UTC timestamp and situation
 * type. Callers anonymize a frame before sharing it; this store does not redact
 * or upload. Profile folder tokens are local-workspace identifiers only.
 */
public final class DiagnosticSnapshotStore {

    public static final int MAX_RETAINED_CAPTURES_PER_ACTIVITY = 50;
    /** Temporary overnight Heal step-trace quota; remove when heal-trace captures are retired. */
    public static final int MAX_RETAINED_HEAL_TRACE_CAPTURES = 100;
    static final String DESKTOP_ACTIVITY = "desktop";
    static final String HEAL_TRACE_ACTIVITY = "healtrace";
    /** Used when the caller has no account context. */
    public static final String SHARED_PROFILE = "shared";

    private static final Logger logger = LoggerFactory.getLogger(DiagnosticSnapshotStore.class);
    static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss.SSS'Z'")
            .withZone(ZoneOffset.UTC);
    private static final Object WRITE_LOCK = new Object();
    private static final Pattern FLAT_CAPTURE = Pattern.compile(
            "^(\\d{8}T\\d{6}\\.\\d{3}Z)-([a-z0-9]+)-(.+)\\.png$");
    private static final Pattern MANAGED_CAPTURE = Pattern.compile("\\d{8}T\\d{6}\\.\\d{3}Z-.+\\.png");

    private final Path workspaceRoot;
    private final BooleanSupplier diagnosticSnapshotsEnabled;
    private final BooleanSupplier desktopSnapshotsEnabled;
    private final DesktopFrameSource desktopFrames;

    public DiagnosticSnapshotStore(Path workspaceRoot) {
        this(workspaceRoot, () -> true, () -> false, () -> Optional.empty());
    }

    DiagnosticSnapshotStore(
            Path workspaceRoot,
            BooleanSupplier desktopSnapshotsEnabled,
            DesktopFrameSource desktopFrames) {
        this(workspaceRoot, () -> true, desktopSnapshotsEnabled, desktopFrames);
    }

    private DiagnosticSnapshotStore(
            Path workspaceRoot,
            BooleanSupplier diagnosticSnapshotsEnabled,
            BooleanSupplier desktopSnapshotsEnabled,
            DesktopFrameSource desktopFrames) {
        this.workspaceRoot = workspaceRoot.toAbsolutePath().normalize();
        this.diagnosticSnapshotsEnabled = diagnosticSnapshotsEnabled;
        this.desktopSnapshotsEnabled = desktopSnapshotsEnabled;
        this.desktopFrames = desktopFrames;
    }

    public static DiagnosticSnapshotStore forCurrentWorkspace() {
        return new DiagnosticSnapshotStore(
                WorkspacePaths.current().root(),
                MissingTemplateSnapshotSettings::enabled,
                () -> MissingTemplateSnapshotSettings.enabled() && DesktopSnapshotSettings.enabled(),
                DesktopFrames.platform());
    }

    public Path directory() {
        return workspaceRoot.resolve("logs").resolve("snapshot");
    }

    /**
     * Saves one PNG under {@code logs/snapshot/<task>/shared/} when no profile is known.
     */
    public Optional<String> write(RawImageData frame, String activity, String type, Instant capturedAt) {
        return write(frame, activity, (AccountDescriptor) null, type, capturedAt);
    }

    /**
     * Saves one PNG under {@code logs/snapshot/<task>/<profile>/}.
     * Retention keeps the newest captures in that profile bucket only.
     */
    public Optional<String> write(RawImageData frame, String activity, AccountDescriptor profile,
                                  String type, Instant capturedAt) {
        return write(frame, activity, profileToken(profile), type, capturedAt);
    }

    /**
     * Saves one PNG under {@code logs/snapshot/<task>/<profileToken>/}.
     */
    public Optional<String> write(RawImageData frame, String activity, String profileKey,
                                  String type, Instant capturedAt) {
        if (capturedAt == null || !isEnabled()) {
            return Optional.empty();
        }
        BufferedImage image;
        try {
            image = ImageConverter.toBufferedImage(frame);
        } catch (RuntimeException failure) {
            return Optional.empty();
        }
        Optional<String> saved = persist(image, activity, profileKey, type, capturedAt);
        if (saved.isPresent() && !DESKTOP_ACTIVITY.equals(activityToken(activity))) {
            accompanyDesktop(type, capturedAt);
        }
        return saved;
    }

    /**
     * Saves one desktop frame when the global setting is on. The returned path
     * uses the {@code desktop} activity so it does not consume another task's quota.
     */
    public Optional<String> captureDesktop(String type, Instant capturedAt) {
        if (!desktopEnabled()) {
            return Optional.empty();
        }
        try {
            Optional<BufferedImage> image = desktopFrames.capture();
            if (image.isEmpty()) {
                return Optional.empty();
            }
            Optional<String> saved = persist(image.get(), DESKTOP_ACTIVITY, SHARED_PROFILE, type, capturedAt);
            if (saved.isEmpty()) {
                logger.warn("Desktop snapshot was captured but not saved.");
            }
            return saved;
        } catch (RuntimeException failure) {
            logger.warn("Desktop snapshot was not saved: {}", failure.toString());
            return Optional.empty();
        }
    }

    private void accompanyDesktop(String type, Instant capturedAt) {
        if (!desktopEnabled()) {
            return;
        }
        captureDesktop(type, capturedAt);
    }

    public boolean isEnabled() {
        try {
            return diagnosticSnapshotsEnabled.getAsBoolean();
        } catch (RuntimeException failure) {
            logger.warn("Diagnostic snapshot setting could not be read: {}", failure.toString());
            return false;
        }
    }

    private boolean desktopEnabled() {
        try {
            return desktopSnapshotsEnabled.getAsBoolean();
        } catch (RuntimeException failure) {
            logger.warn("Desktop snapshot setting could not be read: {}", failure.toString());
            return false;
        }
    }

    private Optional<String> persist(BufferedImage image, String activity, String profileKey,
                                     String type, Instant capturedAt) {
        String activityKey = activityToken(activity);
        String profile = profileToken(profileKey);
        Path partial = null;
        try {
            synchronized (WRITE_LOCK) {
                Path snapshotDirectory = directory();
                Files.createDirectories(snapshotDirectory);
                migrateFlatCaptures(snapshotDirectory);
                Path activityDirectory = snapshotDirectory.resolve(activityKey);
                Files.createDirectories(activityDirectory);
                // Desktop stays flat; do not fold its root PNGs into a profile bucket.
                if (!DESKTOP_ACTIVITY.equals(activityKey)) {
                    migrateActivityRootCaptures(activityDirectory);
                }
                Path leafDirectory = leafDirectory(activityDirectory, activityKey, profile);
                Files.createDirectories(leafDirectory);
                Path target = reserve(leafDirectory, fileName(type, capturedAt));
                partial = leafDirectory.resolve(target.getFileName().toString() + ".partial");
                if (!ImageIO.write(image, "png", partial.toFile())) {
                    Files.deleteIfExists(partial);
                    return Optional.empty();
                }
                moveIntoPlace(partial, target);
                partial = null;
                try {
                    pruneActivity(leafDirectory, retentionLimit(activityKey));
                } catch (IOException retentionFailure) {
                    // The saved capture stays referenceable when retention cannot run.
                }
                return Optional.of(relativePath(activityKey, profile, target.getFileName().toString()));
            }
        } catch (RuntimeException | IOException failure) {
            if (partial != null) {
                try {
                    Files.deleteIfExists(partial);
                } catch (IOException ignored) {
                    // The caller still receives an empty result and continues the cooldown.
                }
            }
            return Optional.empty();
        }
    }

    private static Path leafDirectory(Path activityDirectory, String activityKey, String profile) {
        // Desktop stays flat under logs/snapshot/desktop/ so it does not look like an account.
        if (DESKTOP_ACTIVITY.equals(activityKey)) {
            return activityDirectory;
        }
        return activityDirectory.resolve(profile);
    }

    static String fileName(String type, Instant capturedAt) {
        return TIMESTAMP.format(capturedAt) + "-" + token(type) + ".png";
    }

    /**
     * Activity is one alphanumeric directory name. {@code bear} and
     * {@code beartrap} stay separate directories, so one retention pass
     * cannot delete the other.
     */
    static String activityToken(String value) {
        String normalized = value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (normalized.isBlank()) {
            return "unknown";
        }
        return normalized.length() > 48 ? normalized.substring(0, 48) : normalized;
    }

    /** Stable local folder name: {@code name-id} when possible, otherwise {@code shared}. */
    public static String profileToken(AccountDescriptor profile) {
        if (profile == null) {
            return SHARED_PROFILE;
        }
        return profileToken(profile.getName(), profile.getId());
    }

    public static String profileToken(String displayName, Long accountId) {
        String name = activityToken(displayName);
        if (name.equals("unknown")) {
            name = "profile";
        }
        if (accountId != null) {
            return name + "-" + accountId;
        }
        return name.equals("profile") ? SHARED_PROFILE : name;
    }

    static String profileToken(String profileKey) {
        if (profileKey == null || profileKey.isBlank()) {
            return SHARED_PROFILE;
        }
        String normalized = profileKey.toLowerCase(Locale.ROOT).trim()
                .replaceAll("[^a-z0-9\\-]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.isBlank()) {
            return SHARED_PROFILE;
        }
        return normalized.length() > 64 ? normalized.substring(0, 64).replaceAll("-+$", "") : normalized;
    }

    static String token(String value) {
        String normalized = value == null ? "" : value.toLowerCase(Locale.ROOT).trim();
        normalized = normalized.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (normalized.isBlank()) {
            return "unknown";
        }
        if (normalized.length() > 48) {
            normalized = normalized.substring(0, 48).replaceAll("-+$", "");
        }
        return normalized.isBlank() ? "unknown" : normalized;
    }

    static String relativePath(String activity, String fileName) {
        return relativePath(activity, SHARED_PROFILE, fileName);
    }

    static String relativePath(String activity, String profile, String fileName) {
        String activityKey = activityToken(activity);
        if (DESKTOP_ACTIVITY.equals(activityKey)) {
            return "logs/snapshot/" + activityKey + "/" + fileName;
        }
        return "logs/snapshot/" + activityKey + "/" + profileToken(profile) + "/" + fileName;
    }

    private static Path reserve(Path directory, String fileName) throws IOException {
        String base = fileName.endsWith(".png") ? fileName.substring(0, fileName.length() - 4) : fileName;
        Path candidate = directory.resolve(base + ".png");
        int suffix = 2;
        while (Files.exists(candidate)) {
            if (suffix > 1000) {
                throw new IOException("snapshot name collision limit");
            }
            candidate = directory.resolve(base + "-" + suffix + ".png");
            suffix++;
        }
        return candidate;
    }

    private static void moveIntoPlace(Path partial, Path target) throws IOException {
        try {
            Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(partial, target);
        }
    }

    /**
     * Older builds wrote every capture in {@code logs/snapshot}. The activity
     * token is the single alphanumeric segment after the timestamp, so those
     * files can move into the directory of that routine without a second pass
     * by the operator.
     */
    private static void migrateFlatCaptures(Path snapshotRoot) throws IOException {
        List<Path> files;
        try (Stream<Path> listed = Files.list(snapshotRoot)) {
            files = listed.filter(Files::isRegularFile).toList();
        }
        Set<String> touched = new HashSet<>();
        for (Path file : files) {
            Matcher matcher = FLAT_CAPTURE.matcher(file.getFileName().toString());
            if (!matcher.matches()) {
                continue;
            }
            String activity = matcher.group(2);
            String groupedName = matcher.group(1) + "-" + matcher.group(3) + ".png";
            Path activityDirectory = snapshotRoot.resolve(activity);
            Files.createDirectories(activityDirectory);
            Path shared = activityDirectory.resolve(SHARED_PROFILE);
            Files.createDirectories(shared);
            moveIntoPlace(file, reserve(shared, groupedName));
            touched.add(activity);
        }
        for (String activity : touched) {
            Path shared = snapshotRoot.resolve(activity).resolve(SHARED_PROFILE);
            pruneActivity(shared, retentionLimit(activity));
        }
    }

    /** Pre-profile layout kept PNGs directly under the task folder; move them into {@code shared}. */
    private static void migrateActivityRootCaptures(Path activityDirectory) throws IOException {
        if (!Files.isDirectory(activityDirectory)) {
            return;
        }
        List<Path> rootPngs;
        try (Stream<Path> listed = Files.list(activityDirectory)) {
            rootPngs = listed
                    .filter(Files::isRegularFile)
                    .filter(path -> MANAGED_CAPTURE.matcher(path.getFileName().toString()).matches())
                    .toList();
        }
        if (rootPngs.isEmpty()) {
            return;
        }
        Path shared = activityDirectory.resolve(SHARED_PROFILE);
        Files.createDirectories(shared);
        for (Path file : rootPngs) {
            moveIntoPlace(file, reserve(shared, file.getFileName().toString()));
        }
    }

    static int retentionLimit(String activityKey) {
        return HEAL_TRACE_ACTIVITY.equals(activityKey)
                ? MAX_RETAINED_HEAL_TRACE_CAPTURES
                : MAX_RETAINED_CAPTURES_PER_ACTIVITY;
    }

    private static void pruneActivity(Path directory, int retain) throws IOException {
        List<Path> managed;
        try (Stream<Path> files = Files.list(directory)) {
            managed = files
                    .filter(Files::isRegularFile)
                    .filter(path -> MANAGED_CAPTURE.matcher(path.getFileName().toString()).matches())
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        }
        int excess = managed.size() - retain;
        for (int index = 0; index < excess; index++) {
            Files.deleteIfExists(managed.get(index));
        }
    }
}
