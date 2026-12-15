package dev.frostguard.engine.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.vision.ocr.ResilientOcrExecutor;
import dev.frostguard.api.domain.PointData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdaptiveCalibrationEngineTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void cleanup() {
        AdaptiveCalibrationSettings.clearTestOverrides();
        FrameEpochGuard.resetAll();
    }

    @Test
    void preservesExactConfiguredPollDelayWhenFeatureFlagIsOff() {
        AdaptiveCalibrationSettings.setTestOverrides(false, true);
        AdaptiveCalibrationEngine engine = new AdaptiveCalibrationEngine(
                new DeviceCalibrationStore(tempDir), new RecognitionMetrics());

        long delay = engine.nextPollDelayMs("dev-1", TransitionCategory.TEMPLATE_POLL, 500L, 180L, 1);

        assertEquals(500L, delay, "Disabled calibration must leave configured polling delays untouched");
    }

    @Test
    void adaptsPollDelayToAccountForCaptureTimeWhenFeatureFlagIsOn() {
        AdaptiveCalibrationSettings.setTestOverrides(true, true);
        AdaptiveCalibrationEngine engine = new AdaptiveCalibrationEngine(
                new DeviceCalibrationStore(tempDir), new RecognitionMetrics());

        long delay = engine.nextPollDelayMs("dev-1", TransitionCategory.TEMPLATE_POLL, 500L, 120L, 1);

        assertEquals(380L, delay,
                "Enabled calibration should subtract capture time from configured cadence (500 - 120 = 380ms)");

        long slowCaptureDelay = engine.nextPollDelayMs("dev-1", TransitionCategory.TEMPLATE_POLL, 500L, 900L, 2);
        assertEquals(166L, slowCaptureDelay,
                "Slow captures should still keep at least one-third of configured delay as ADB breathing room");
    }

    @Test
    void adaptiveOcrSchedulerRejectsStaleFramesAndRecordsTelemetry() {
        AdaptiveCalibrationSettings.setTestOverrides(true, true);
        RecognitionMetrics metrics = new RecognitionMetrics();
        AdaptiveCalibrationEngine engine = new AdaptiveCalibrationEngine(
                new DeviceCalibrationStore(tempDir), metrics);
        AdaptiveOcrScheduler scheduler = new AdaptiveOcrScheduler(engine);

        long preTapEpoch = FrameEpochGuard.currentEpoch("dev-ocr");
        FrameEpochGuard.onInputDispatched("dev-ocr");

        assertFalse(scheduler.allowOcrOnFrame("dev-ocr", preTapEpoch));
        assertEquals(1L, metrics.totalStaleRejections());

        ResilientOcrExecutor<String> executor = scheduler.executorFor(
                "dev-ocr", (cfg, tl, br) -> "12:34:56");
        String parsed = executor.attemptRecognition(
                new PointData(0, 0), new PointData(10, 10),
                2, 50L, null, s -> !s.isBlank(), s -> s);

        assertEquals("12:34:56", parsed);
        assertEquals(1L, metrics.totalOcrCalls());
    }

    @Test
    void settingsDefaultsAreCalibrationOnAndTelemetryOn() {
        assertTrue(AdaptiveCalibrationSettings.enabled(Map.of()));
        assertTrue(AdaptiveCalibrationSettings.telemetryEnabled(Map.of()));
        assertFalse(AdaptiveCalibrationSettings.enabled(Map.of("ADAPTIVE_CALIBRATION_ENABLED_BOOL", "false")));
    }

    @Test
    void calibrationLayerDoesNotReferenceDelayedTaskOrTaskExecutionTiming() throws Exception {
        Path calibrationDir = Path.of("src", "main", "java", "dev", "frostguard", "engine", "calibration");
        assertTrue(Files.isDirectory(calibrationDir), "Expected calibration source directory at " + calibrationDir);

        List<String> forbiddenTokens = List.of("DelayedTask", "sleepTask", "dev.frostguard.tasks");
        try (Stream<Path> files = Files.list(calibrationDir)) {
            List<Path> javaFiles = files.filter(p -> p.toString().endsWith(".java")).toList();
            assertFalse(javaFiles.isEmpty());
            for (Path file : javaFiles) {
                String content = Files.readString(file);
                for (String token : forbiddenTokens) {
                    assertFalse(content.contains(token),
                            "Calibration layer file " + file.getFileName()
                                    + " must not reference task execution token: " + token);
                }
            }
        }
    }
}
