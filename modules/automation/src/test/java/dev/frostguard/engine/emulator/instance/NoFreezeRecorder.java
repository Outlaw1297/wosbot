package dev.frostguard.engine.emulator.instance;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Optional;

/** A recorder for tests in which nothing freezes. */
final class NoFreezeRecorder {

    private NoFreezeRecorder() {
    }

    static MuMuFreezeRecorder create() {
        return new MuMuFreezeRecorder(Path.of("missing-mumu"), () -> {
            throw new AssertionError("nothing froze");
        }, new MuMuInstanceProcesses(Optional::empty), (pid, target) -> { }, Clock.systemUTC());
    }
}
