package dev.frostguard.engine.emulator;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.service.ProfileService;

/**
 * Short-TTL cache of {@link ProfileService#fetchAllAccounts()} for fairness peeks
 * and label lookups that would otherwise hit the DB on every scheduler tick.
 */
public final class ProfileRosterCache {

    private static final long TTL_MS = 1_000L;

    private static final AtomicReference<Snapshot> SNAPSHOT = new AtomicReference<>(Snapshot.empty());

    private ProfileRosterCache() {
    }

    public static List<AccountDescriptor> accounts() {
        long now = System.currentTimeMillis();
        Snapshot current = SNAPSHOT.get();
        if (current.accounts != null && now - current.loadedAtMs < TTL_MS) {
            return current.accounts;
        }
        List<AccountDescriptor> fresh = ProfileService.obtain().fetchAllAccounts();
        List<AccountDescriptor> immutable = fresh == null
                ? List.of()
                : Collections.unmodifiableList(List.copyOf(fresh));
        Snapshot next = new Snapshot(immutable, now);
        SNAPSHOT.compareAndSet(current, next);
        Snapshot latest = SNAPSHOT.get();
        return latest.accounts != null ? latest.accounts : immutable;
    }

    /** Test hook: drop the cached roster. */
    public static void invalidate() {
        SNAPSHOT.set(Snapshot.empty());
    }

    private record Snapshot(List<AccountDescriptor> accounts, long loadedAtMs) {
        static Snapshot empty() {
            return new Snapshot(null, 0L);
        }
    }
}
