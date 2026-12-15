package dev.frostguard.engine.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DeviceCalibrationStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void persistsAndRestoresLearnedProfileAcrossStoreInstances() {
        DeviceCalibrationStore writer = new DeviceCalibrationStore(tempDir);
        DeviceCalibrationProfile profile = writer.profileFor("emu-5");
        for (int i = 0; i < 6; i++) {
            profile.recordScreencapLatency(120L);
            profile.recordTransitionVerified(TransitionCategory.SIDEBAR_OPEN, 320L, 1);
        }
        writer.save(profile);

        DeviceCalibrationStore reader = new DeviceCalibrationStore(tempDir);
        DeviceCalibrationProfile restored = reader.profileFor("emu-5");

        assertEquals(profile.screencapLatencyMs(), restored.screencapLatencyMs());
        assertEquals(profile.pollIntervalMs(), restored.pollIntervalMs());
        assertEquals(profile.transitionSettleMs(TransitionCategory.SIDEBAR_OPEN),
                restored.transitionSettleMs(TransitionCategory.SIDEBAR_OPEN));
        assertEquals(profile.totalObservations(), restored.totalObservations());
    }

    @Test
    void clampsExtremeLatenciesAndBacksOffOnStaleObservations() {
        DeviceCalibrationProfile profile = new DeviceCalibrationProfile("emu-2");
        for (int i = 0; i < 20; i++) {
            profile.recordScreencapLatency(1L);
        }
        assertTrue(profile.screencapLatencyMs() >= DeviceCalibrationProfile.MIN_SCREENCAP_MS);

        long beforePoll = profile.pollIntervalMs();
        profile.recordStaleObservation();
        profile.recordStaleObservation();

        assertEquals(2L, profile.staleObservationCount());
        assertEquals(2, profile.backoffLevel());
        assertTrue(profile.pollIntervalMs() > beforePoll,
                "Stale observations should conservatively increase recognition poll interval");
    }

    @Test
    void recoversCleanlyFromCorruptCalibrationJson() throws Exception {
        DeviceCalibrationStore store = new DeviceCalibrationStore(tempDir);
        Path corruptFile = store.fileFor("emu-corrupt");
        Files.createDirectories(corruptFile.getParent());
        Files.writeString(corruptFile, "{ not valid json !!!");

        DeviceCalibrationProfile profile = store.profileFor("emu-corrupt");

        assertEquals(TransitionCategory.SIDEBAR_OPEN.defaultSettleMs(),
                profile.transitionSettleMs(TransitionCategory.SIDEBAR_OPEN));
        assertEquals(0L, profile.staleObservationCount());
    }
}
