package dev.frostguard.engine.listener;

import java.time.Duration;
import java.time.Instant;

/** Receives city-shield status updates for tracked accounts. */
public interface CityShieldChangeListener {

    void onShieldStatusChanged(Long accountId, boolean shielded, Instant expiresAt, Duration remaining);
}
