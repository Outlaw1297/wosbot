package dev.frostguard.engine.service;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.runtime.WorkspacePaths;

/**
 * Keeps the last known stamina and city shield of each account across restarts. The values are
 * only a starting point: tasks read both again from the game.
 */
public final class AccountStatusStore {

    private static final Logger log = LoggerFactory.getLogger(AccountStatusStore.class);
    static final String FILE_NAME = "account-status.properties";
    private static final String STAMINA = "stamina.";
    private static final String SHIELD = "shield.";

    /** @param savedAt when {@code level} was current; @param readAt when the game was last read */
    record Stamina(int level, Instant savedAt, Instant readAt) {
    }

    private final Path file;
    private final Map<String, String> values = new TreeMap<>();
    private boolean writeFailed;

    AccountStatusStore(Path file) {
        this.file = file;
        load();
    }

    /** Restores the saved status of this workspace and saves later changes. */
    public static void attachToWorkspace() {
        AccountStatusStore store = new AccountStatusStore(
                WorkspacePaths.current().cache().resolve(FILE_NAME));
        int stamina = StaminaService.getServices().attach(store);
        int shields = CityShieldService.getServices().attach(store);
        log.info("Restored saved status: stamina for {} account(s), {} active city shield(s)", stamina, shields);
    }

    /** SQLite can give the id of a deleted account to the next one. */
    static void forgetAccount(long account) {
        CityShieldService.getServices().clear(account);
        StaminaService.getServices().forget(account);
    }

    synchronized Map<Long, Stamina> stamina() {
        Map<Long, Stamina> result = new HashMap<>();
        values.forEach((key, value) -> {
            if (!key.startsWith(STAMINA)) {
                return;
            }
            try {
                String[] parts = value.split(",");
                int level = Integer.parseInt(parts[0]);
                if (parts.length == 3 && level >= 0) {
                    result.put(Long.parseLong(key.substring(STAMINA.length())),
                            new Stamina(level, instant(parts[1]), instant(parts[2])));
                }
            } catch (RuntimeException malformed) {
                log.warn("Ignoring unreadable saved status {}={}", key, value);
            }
        });
        return result;
    }

    synchronized Map<Long, Instant> shields() {
        Map<Long, Instant> result = new HashMap<>();
        values.forEach((key, value) -> {
            if (!key.startsWith(SHIELD)) {
                return;
            }
            try {
                result.put(Long.parseLong(key.substring(SHIELD.length())), instant(value));
            } catch (RuntimeException malformed) {
                log.warn("Ignoring unreadable saved status {}={}", key, value);
            }
        });
        return result;
    }

    synchronized void saveStamina(long account, Stamina stamina) {
        values.put(STAMINA + account, stamina.level() + "," + stamina.savedAt().toEpochMilli() + ","
                + stamina.readAt().toEpochMilli());
        write();
    }

    /** @param expiresAt null when the account has no shield */
    synchronized void saveShield(long account, Instant expiresAt) {
        String before = expiresAt == null
                ? values.remove(SHIELD + account)
                : values.put(SHIELD + account, Long.toString(expiresAt.toEpochMilli()));
        if (before != null || expiresAt != null) {
            write();
        }
    }

    synchronized void forget(long account) {
        boolean removed = values.remove(STAMINA + account) != null;
        removed |= values.remove(SHIELD + account) != null;
        if (removed) {
            write();
        }
    }

    private static Instant instant(String millis) {
        return Instant.ofEpochMilli(Long.parseLong(millis));
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        Properties saved = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            saved.load(reader);
        } catch (IOException | IllegalArgumentException failure) {
            log.warn("Could not read saved account status {}: {}", file, failure.toString());
            return;
        }
        saved.stringPropertyNames().forEach(key -> values.put(key, saved.getProperty(key)));
    }

    private void write() {
        Properties saved = new Properties();
        saved.putAll(values);
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                saved.store(writer, null);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            writeFailed = false;
        } catch (IOException failure) {
            if (!writeFailed) {
                log.warn("Could not save account status to {}: {}", file, failure.toString());
            }
            writeFailed = true;
        }
    }
}
