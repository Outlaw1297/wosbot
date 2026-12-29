package dev.frostguard.tasks.alliance;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

import dev.frostguard.api.domain.PointData;

/**
 * Walks the shared Alliance Mobilization board and rejects tasks of the selected
 * groups. The description in the opened task decides, not its icon. Accept is
 * never tapped, and a task that cannot be read or named stays on the board. When
 * a visit stops early, the last screen is left open for the diagnostic frame.
 */
final class SharedMissionVisit {

    static final int MAX_PAGES = 8;
    static final int SETTLE_CHECKS = 5;
    static final long CHECK_MS = 400;
    /** A rejected task is replaced after 30 minutes. */
    static final int REPLACEMENT_MINUTES = 30;

    private static final int SETTLE_MINUTES = 1;
    private static final int RETRY_MINUTES = 5;

    private SharedMissionVisit() {
    }

    enum Outcome {
        CHECKED,
        /** Every slot was empty or taken, or the event is in its ranking stage. */
        NOTHING_OPEN,
        /** The game offers Accept but no Refresh, so the character is below R4. */
        NOT_ALLOWED,
        /** A screen did not react as expected. */
        UNVERIFIED
    }

    record Result(Outcome outcome, int refreshed, String reason) {
    }

    enum Popup {
        CLOSED,
        REFRESHABLE,
        /** Accept without Refresh. */
        ACCEPT_ONLY,
        /** A member already holds this task. */
        TAKEN
    }

    interface Host {
        /** Open tasks on this page whose whole card is visible. */
        List<PointData> openCards();

        /** Whether the same icon was already kept, so its popup need not be opened again. */
        boolean isKnownToStay(PointData card);

        void rememberToStay(PointData card);

        void openCard(PointData card);

        Popup popup();

        String readDescription();

        /** Reports an opened task that no group covers, while its popup is still visible. */
        void reportUnnamed(String description);

        void requestRefresh();

        /** True only for the free rejection prompt that names the replacement time. */
        boolean isRejectionPrompt();

        void confirmRejection();

        /** True when the board is visible and this slot no longer offers a task. */
        boolean isCardGone(PointData card);

        void closePopup();

        /** Returns {@code false} at the end of the board. */
        boolean nextPage();

        void sleep(long millis);

        void info(String message);
    }

    static Result run(Host host, Set<SharedMissionGroup> unwanted) {
        int refreshed = 0;
        boolean anyOpen = false;
        for (int page = 1; page <= MAX_PAGES; page++) {
            for (PointData card : host.openCards()) {
                anyOpen = true;
                if (host.isKnownToStay(card)) {
                    continue;
                }
                host.openCard(card);
                Popup popup = awaitPopup(host);
                if (popup == Popup.CLOSED) {
                    return unverified(refreshed, "A shared task did not open");
                }
                if (popup == Popup.ACCEPT_ONLY) {
                    return new Result(Outcome.NOT_ALLOWED, refreshed,
                            "The game shows no Refresh button, so this character is not R4 or R5");
                }
                if (popup == Popup.TAKEN) {
                    host.closePopup();
                    continue;
                }

                String description = host.readDescription();
                Optional<SharedMissionGroup> group = SharedMissionGroup.of(description);
                if (group.isEmpty() || !unwanted.contains(group.get())) {
                    if (group.isEmpty()) {
                        host.reportUnnamed(description);
                    } else {
                        host.rememberToStay(card);
                    }
                    host.closePopup();
                    continue;
                }

                host.info("Refreshing " + group.get() + " task: " + description);
                host.requestRefresh();
                if (!await(host, host::isRejectionPrompt)) {
                    return unverified(refreshed,
                            "The free rejection prompt did not appear for: " + description);
                }
                host.confirmRejection();
                if (!await(host, () -> host.isCardGone(card))) {
                    return unverified(refreshed, "The task was still there after: " + description);
                }
                refreshed++;
            }
            if (!host.nextPage()) {
                break;
            }
        }
        return new Result(anyOpen ? Outcome.CHECKED : Outcome.NOTHING_OPEN, refreshed,
                "The board was checked and " + refreshed + " tasks were refreshed");
    }

    private static Popup awaitPopup(Host host) {
        Popup popup = Popup.CLOSED;
        for (int check = 1; check <= SETTLE_CHECKS; check++) {
            host.sleep(CHECK_MS);
            popup = host.popup();
            // The buttons can fade in after the title, so only a complete popup ends the wait early.
            if (popup == Popup.REFRESHABLE) {
                return popup;
            }
        }
        return popup;
    }

    private static boolean await(Host host, BooleanSupplier condition) {
        for (int check = 1; check <= SETTLE_CHECKS; check++) {
            host.sleep(CHECK_MS);
            if (condition.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }

    private static Result unverified(int refreshed, String reason) {
        return new Result(Outcome.UNVERIFIED, refreshed, reason);
    }

    /**
     * New tasks appear half an hour after a rejection or completion, so the board
     * is read on that rhythm. A screen that did not react is tried again soon, and
     * falls back to that rhythm when it keeps failing. A character below R4, or a
     * board that stays empty, waits for the next day.
     */
    static LocalDateTime nextVisit(Outcome outcome, LocalDateTime now, LocalDateTime dailyReset,
            boolean repeated) {
        LocalDateTime soon = now.plusMinutes(REPLACEMENT_MINUTES + SETTLE_MINUTES);
        LocalDateTime tomorrow = dailyReset.plusMinutes(SETTLE_MINUTES);
        return switch (outcome) {
            case CHECKED -> soon;
            case UNVERIFIED -> repeated ? soon : now.plusMinutes(RETRY_MINUTES);
            case NOTHING_OPEN -> repeated ? tomorrow : soon;
            case NOT_ALLOWED -> tomorrow;
        };
    }
}
