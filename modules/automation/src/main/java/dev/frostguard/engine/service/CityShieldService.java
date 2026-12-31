package dev.frostguard.engine.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.engine.listener.CityShieldChangeListener;

/**
 * Tracks per-account city shield expiry for UI status and schedule helpers.
 * Thread-safe for concurrent reads and writes from task queues.
 */
public final class CityShieldService {

    private static final Logger log = LoggerFactory.getLogger(CityShieldService.class);

    private record ShieldSlot(Instant expiresAt, Instant lastTouched) {
        boolean isActive(Instant now) {
            return expiresAt != null && expiresAt.isAfter(now);
        }

        Duration remaining(Instant now) {
            if (!isActive(now)) {
                return Duration.ZERO;
            }
            return Duration.between(now, expiresAt);
        }
    }

    private static volatile CityShieldService instance;

    private final ConcurrentHashMap<Long, ShieldSlot> slots = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<CityShieldChangeListener> observers = new CopyOnWriteArrayList<>();
    private final Clock clock;
    private volatile AccountStatusStore store;

    CityShieldService(Clock clock) {
        this.clock = clock;
    }

    /** Restores shields that are still active and saves later changes. Returns how many were restored. */
    int attach(AccountStatusStore saved) {
        Instant now = Instant.now(clock);
        int restored = 0;
        for (var entry : saved.shields().entrySet()) {
            if (entry.getValue().isAfter(now)) {
                slots.putIfAbsent(entry.getKey(), new ShieldSlot(entry.getValue(), now));
                restored++;
            } else {
                saved.saveShield(entry.getKey(), null);
            }
        }
        store = saved;
        return restored;
    }

    private void keep(Long accountId, Instant expiresAt) {
        AccountStatusStore saved = store;
        if (saved != null) {
            saved.saveShield(accountId, expiresAt);
        }
    }

    public static CityShieldService getServices() {
        CityShieldService local = instance;
        if (local == null) {
            synchronized (CityShieldService.class) {
                local = instance;
                if (local == null) {
                    local = new CityShieldService(Clock.systemUTC());
                    instance = local;
                }
            }
        }
        return local;
    }

    /** Test-only reset. */
    public static void resetForTests(Clock clock) {
        synchronized (CityShieldService.class) {
            instance = new CityShieldService(clock == null ? Clock.systemUTC() : clock);
        }
    }

    public void addCityShieldChangeListener(CityShieldChangeListener listener) {
        if (listener != null) {
            observers.addIfAbsent(listener);
        }
    }

    public void removeCityShieldChangeListener(CityShieldChangeListener listener) {
        observers.remove(listener);
    }

    public void recordActive(Long accountId, Duration remaining) {
        if (accountId == null) {
            return;
        }
        Instant now = Instant.now(clock);
        Instant expires = remaining == null || remaining.isZero() || remaining.isNegative()
                ? now
                : now.plus(remaining);
        if (remaining == null || remaining.isZero() || remaining.isNegative()) {
            clear(accountId);
            return;
        }
        slots.put(accountId, new ShieldSlot(expires, now));
        keep(accountId, expires);
        notifyObservers(accountId, true, expires, remaining);
        log.debug("City shield active for account {}: remaining {}", accountId, remaining);
    }

    public void recordActiveUntil(Long accountId, Instant expiresAt) {
        if (accountId == null) {
            return;
        }
        Instant now = Instant.now(clock);
        if (expiresAt == null || !expiresAt.isAfter(now)) {
            clear(accountId);
            return;
        }
        Duration remaining = Duration.between(now, expiresAt);
        slots.put(accountId, new ShieldSlot(expiresAt, now));
        keep(accountId, expiresAt);
        notifyObservers(accountId, true, expiresAt, remaining);
    }

    public void clear(Long accountId) {
        if (accountId == null) {
            return;
        }
        slots.remove(accountId);
        keep(accountId, null);
        notifyObservers(accountId, false, null, Duration.ZERO);
    }

    public boolean isShielded(Long accountId) {
        ShieldSlot slot = slots.get(accountId);
        return slot != null && slot.isActive(Instant.now(clock));
    }

    public Optional<Instant> expiresAt(Long accountId) {
        ShieldSlot slot = slots.get(accountId);
        Instant now = Instant.now(clock);
        if (slot == null || !slot.isActive(now)) {
            return Optional.empty();
        }
        return Optional.of(slot.expiresAt());
    }

    public Duration remaining(Long accountId) {
        ShieldSlot slot = slots.get(accountId);
        Instant now = Instant.now(clock);
        if (slot == null) {
            return Duration.ZERO;
        }
        return slot.remaining(now);
    }

    public static String formatRemaining(Duration remaining) {
        if (remaining == null || remaining.isZero() || remaining.isNegative()) {
            return "Unprotected";
        }
        long totalSeconds = remaining.getSeconds();
        long days = totalSeconds / 86_400;
        long hours = (totalSeconds % 86_400) / 3_600;
        long minutes = (totalSeconds % 3_600) / 60;
        long seconds = totalSeconds % 60;
        if (days > 0) {
            return String.format("%dd %02d:%02d:%02d", days, hours, minutes, seconds);
        }
        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }

    public static String formatStatus(boolean shielded, Duration remaining) {
        if (!shielded) {
            return "Unprotected";
        }
        return "Shielded " + formatRemaining(remaining);
    }

    private void notifyObservers(Long accountId, boolean shielded, Instant expiresAt, Duration remaining) {
        for (CityShieldChangeListener observer : observers) {
            try {
                observer.onShieldStatusChanged(accountId, shielded, expiresAt, remaining);
            } catch (RuntimeException ex) {
                log.warn("City shield listener failed for account {}: {}", accountId, ex.toString());
            }
        }
    }
}
