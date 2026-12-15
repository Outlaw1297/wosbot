package dev.frostguard.engine.calibration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.frostguard.api.runtime.WorkspacePaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persists per-device {@link DeviceCalibrationProfile} JSON files under the
 * workspace config directory. Corrupt or missing files fall back cleanly to
 * safe defaults without blocking automation.
 */
public final class DeviceCalibrationStore {

    private static final Logger logger = LoggerFactory.getLogger(DeviceCalibrationStore.class);
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);
    private static final long FLUSH_INTERVAL_MS = 15_000L;

    private final Path directory;
    private final ConcurrentHashMap<String, DeviceCalibrationProfile> profiles = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> lastFlushedMs = new ConcurrentHashMap<>();

    public DeviceCalibrationStore() {
        this(WorkspacePaths.current().config().resolve("calibration"));
    }

    public DeviceCalibrationStore(Path directory) {
        this.directory = Objects.requireNonNull(directory, "directory");
    }

    public Path directory() {
        return directory;
    }

    public DeviceCalibrationProfile profileFor(String deviceKey) {
        String key = normalizeKey(deviceKey);
        return profiles.computeIfAbsent(key, this::loadOrDefault);
    }

    /** Flushes the device profile if its periodic flush interval has elapsed. */
    public void flushIfDue(String deviceKey) {
        String key = normalizeKey(deviceKey);
        DeviceCalibrationProfile profile = profiles.get(key);
        if (profile == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Long previous = lastFlushedMs.get(key);
        if (previous == null || now - previous >= FLUSH_INTERVAL_MS) {
            save(profile);
            lastFlushedMs.put(key, now);
        }
    }

    /** Flushes all in-memory profiles to disk atomically. */
    public void flushAll() {
        long now = System.currentTimeMillis();
        for (Map.Entry<String, DeviceCalibrationProfile> entry : profiles.entrySet()) {
            save(entry.getValue());
            lastFlushedMs.put(entry.getKey(), now);
        }
    }

    public void save(DeviceCalibrationProfile profile) {
        Objects.requireNonNull(profile, "profile");
        String key = normalizeKey(profile.deviceKey());
        Path target = fileFor(key);
        Path temp = directory.resolve(sanitizeFilename(key) + ".json.tmp");
        try {
            Files.createDirectories(directory);
            ObjectNode root = serialize(profile.snapshot());
            MAPPER.writeValue(temp.toFile(), root);
            Files.move(temp, target,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicFailure) {
            try {
                if (Files.exists(temp)) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException fallbackFailure) {
                logger.warn("Failed to persist calibration profile {}: {}", key, fallbackFailure.toString());
            }
        }
    }

    Path fileFor(String deviceKey) {
        return directory.resolve(sanitizeFilename(normalizeKey(deviceKey)) + ".json");
    }

    private DeviceCalibrationProfile loadOrDefault(String key) {
        DeviceCalibrationProfile profile = new DeviceCalibrationProfile(key);
        Path file = fileFor(key);
        if (!Files.isRegularFile(file)) {
            return profile;
        }
        try {
            JsonNode root = MAPPER.readTree(file.toFile());
            if (root != null && root.isObject()) {
                profile.restore(deserialize(key, root));
            }
        } catch (IOException | RuntimeException failure) {
            logger.warn("Ignoring corrupt calibration profile at {}; using defaults: {}",
                    file, failure.toString());
        }
        return profile;
    }

    private static ObjectNode serialize(DeviceCalibrationProfile.Snapshot snapshot) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("deviceKey", snapshot.deviceKey());
        root.put("screencapLatencyMs", snapshot.screencapLatencyMs());
        root.put("initialPollDelayMs", snapshot.initialPollDelayMs());
        root.put("pollIntervalMs", snapshot.pollIntervalMs());
        root.put("stabilityDeltaThreshold", snapshot.stabilityDeltaThreshold());
        root.put("staleObservationCount", snapshot.staleObservationCount());
        root.put("totalObservations", snapshot.totalObservations());
        root.put("backoffLevel", snapshot.backoffLevel());
        ObjectNode transitions = root.putObject("transitionSettleMs");
        if (snapshot.transitionSettleMs() != null) {
            for (Map.Entry<TransitionCategory, Long> entry : snapshot.transitionSettleMs().entrySet()) {
                transitions.put(entry.getKey().name(), entry.getValue());
            }
        }
        return root;
    }

    private static DeviceCalibrationProfile.Snapshot deserialize(String key, JsonNode root) {
        EnumMap<TransitionCategory, Long> transitions = new EnumMap<>(TransitionCategory.class);
        JsonNode transNode = root.path("transitionSettleMs");
        if (transNode.isObject()) {
            for (TransitionCategory category : TransitionCategory.values()) {
                JsonNode val = transNode.get(category.name());
                if (val != null && val.isNumber()) {
                    transitions.put(category, val.asLong());
                }
            }
        }
        return new DeviceCalibrationProfile.Snapshot(
                key,
                root.path("screencapLatencyMs").asLong(220L),
                root.path("initialPollDelayMs").asLong(150L),
                root.path("pollIntervalMs").asLong(200L),
                root.path("stabilityDeltaThreshold").asDouble(DeviceCalibrationProfile.DEFAULT_STABILITY_DELTA),
                transitions,
                root.path("staleObservationCount").asLong(0L),
                root.path("totalObservations").asLong(0L),
                root.path("backoffLevel").asInt(0));
    }

    private static String normalizeKey(String deviceKey) {
        return deviceKey == null || deviceKey.isBlank() ? "default" : deviceKey.trim();
    }

    private static String sanitizeFilename(String key) {
        return key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
    }
}
