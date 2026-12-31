package dev.frostguard.tasks.alliance;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Passes scouting orders from the panel to the task queue, and progress back to the panel. */
public final class AllianceScoutRuns {

    private static final Map<Long, Order> ORDERS = new ConcurrentHashMap<>();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private AllianceScoutRuns() {
    }

    /**
     * @param allianceTag only cities that show exactly this tag are scouted
     * @param minimumLevel lowest furnace level worth a scout, where FC1 is 31 and FC10 is 40
     */
    public record Order(String allianceTag, int minimumLevel, List<ScoutTarget> targets) {
    }

    /**
     * @param outcome in words, for the operator
     * @param sentAt when the scout left, or empty
     * @param report {@code null} without a readable report
     */
    public record CityResult(ScoutTarget target, String outcome, String sentAt, ScoutReport report) {
    }

    public enum State {
        RUNNING,
        FINISHED,
        FAILED
    }

    /** @param file the saved results, or {@code null} */
    public record Event(Long profileId, State state, String message, List<CityResult> results, Path file) {
    }

    @FunctionalInterface
    public interface Listener {
        void onScoutEvent(Event event);
    }

    /** An order is kept in memory only, so a restart never sends scouts on its own. */
    public static void order(Long profileId, Order order) {
        ORDERS.put(profileId, order);
    }

    static Optional<Order> take(Long profileId) {
        return Optional.ofNullable(ORDERS.remove(profileId));
    }

    public static void addListener(Listener listener) {
        LISTENERS.add(listener);
    }

    static void publish(Event event) {
        LISTENERS.forEach(listener -> listener.onScoutEvent(event));
    }
}
