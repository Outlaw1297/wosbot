package dev.frostguard.engine.schedule;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An emulator left running after its profile released the slot is not covered
 * by the per-queue idle timer. Remember when it was first seen without a slot
 * and close it once that has lasted the configured idle time.
 *
 * <p>When the number of running emulators already exceeds the configured max,
 * unowned instances are closed immediately so peer-handoff gaps cannot leave
 * the host over capacity for a full idle window.
 */
final class UnownedEmulatorWatch {

    private final Map<String, Long> unownedSinceMs = new HashMap<>();

    synchronized List<String> selectForClose(Set<String> running, Set<String> slotted, long nowMs, long idleMs) {
        return selectForClose(running, slotted, Set.of(), nowMs, idleMs, Integer.MAX_VALUE);
    }

    synchronized List<String> selectForClose(
            Set<String> running,
            Set<String> slotted,
            Set<String> reservedHandoffs,
            long nowMs,
            long idleMs,
            int maxRunning) {
        Set<String> protectedDevices = new HashSet<>();
        if (slotted != null) {
            protectedDevices.addAll(slotted);
        }
        if (reservedHandoffs != null) {
            protectedDevices.addAll(reservedHandoffs);
        }

        unownedSinceMs.keySet().removeIf(id -> !running.contains(id) || protectedDevices.contains(id));
        List<String> close = new ArrayList<>();
        Set<String> selected = new HashSet<>();

        if (maxRunning > 0 && running.size() > maxRunning) {
            int excess = running.size() - maxRunning;
            List<String> unowned = new ArrayList<>();
            for (String id : running) {
                if (id == null || id.isBlank() || protectedDevices.contains(id)) {
                    continue;
                }
                unownedSinceMs.computeIfAbsent(id, ignored -> nowMs);
                unowned.add(id);
            }
            unowned.sort(Comparator.comparingLong(id -> unownedSinceMs.getOrDefault(id, nowMs)));
            for (String id : unowned) {
                if (selected.size() >= excess) {
                    break;
                }
                selected.add(id);
                close.add(id);
            }
        }

        for (String id : running) {
            if (id == null || id.isBlank() || protectedDevices.contains(id) || selected.contains(id)) {
                continue;
            }
            long since = unownedSinceMs.computeIfAbsent(id, ignored -> nowMs);
            if (nowMs - since >= idleMs) {
                selected.add(id);
                close.add(id);
            }
        }
        return close;
    }
}
