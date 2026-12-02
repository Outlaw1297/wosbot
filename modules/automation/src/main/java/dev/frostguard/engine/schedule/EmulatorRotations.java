package dev.frostguard.engine.schedule;

import java.util.concurrent.ConcurrentHashMap;

/** One rotation per emulator, shared by the profiles that use that device. */
final class EmulatorRotations {

    private static final ConcurrentHashMap<String, ProfileRotation> BY_EMULATOR = new ConcurrentHashMap<>();

    private EmulatorRotations() { }

    static ProfileRotation forEmulator(String emulatorNumber) {
        String key = emulatorNumber == null || emulatorNumber.isBlank() ? "" : emulatorNumber;
        return BY_EMULATOR.computeIfAbsent(key, ignored -> new ProfileRotation());
    }

    static void resetAll() {
        BY_EMULATOR.clear();
    }
}
