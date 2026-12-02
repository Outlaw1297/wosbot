package dev.frostguard.engine.schedule;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An emulator left running after its profile released the slot is not covered
 * by the per-queue idle timer. Remember when it was first seen without a slot
 * and close it once that has lasted the configured idle time.
 */
final class UnownedEmulatorWatch {

    private final Map<String, Long> unownedSinceMs = new HashMap<>();

    synchronized List<String> selectForClose(Set<String> running, Set<String> slotted, long nowMs, long idleMs) {
        unownedSinceMs.keySet().removeIf(id -> !running.contains(id) || slotted.contains(id));
        List<String> close = new ArrayList<>();
        for (String id : running) {
            if (id == null || id.isBlank() || slotted.contains(id)) {
                continue;
            }
            long since = unownedSinceMs.computeIfAbsent(id, ignored -> nowMs);
            if (nowMs - since >= idleMs) {
                close.add(id);
            }
        }
        return close;
    }
}
