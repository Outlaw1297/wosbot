package dev.frostguard.engine.emulator.instance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MuMuPlayerStateTest {

    /** {@code MuMuManager api -v 1 player_state} with the instance closed, MuMu 15.0 (18 Dec 2026). */
    private static final String CLOSED = """
            current select player index: 1
            main status changed: status=2 pid=0 privilege=0
            main status changed: status=2 pid=18836 privilege=0main launch: pid=18836 privilege=0

            check player state: state=
            """;

    @Test
    void readsTheStateMuMuReportsForThePlayer() {
        assertEquals("", MuMuEmulatorInstance.playerState(CLOSED));
        assertEquals("stopping", MuMuEmulatorInstance.playerState(CLOSED.replace("state=\n", "state=stopping\n")));
        assertEquals("start_finished",
                MuMuEmulatorInstance.playerState(CLOSED.replace("state=\n", "state=start_finished\n")));
    }

    @Test
    void reportsNoStateForMissingOutput() {
        assertEquals("", MuMuEmulatorInstance.playerState(null));
        assertEquals("", MuMuEmulatorInstance.playerState("MuMuManager: unknown command"));
    }
}
