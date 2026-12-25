package dev.frostguard.tasks.economy;

import java.time.LocalDateTime;

import dev.frostguard.api.domain.PointData;

/**
 * Buys the weekly list from an open Labyrinth Shop. Nothing is paid unless the
 * Buy dialog names the expected item at the expected price, and nothing more
 * is bought after a payment whose balance change was not seen.
 */
final class LabyrinthShopVisit {

    static final int DIALOG_CHECKS = 5;
    static final int BALANCE_CHECKS = 6;
    static final long CHECK_MS = 500;

    private static final int FIRST_RETRY_MINUTES = 30;
    private static final int RESET_SETTLE_MINUTES = 1;

    private LabyrinthShopVisit() {
    }

    enum Outcome {
        /** Every listed item shows Sold out. */
        WEEK_COMPLETE,
        /** Glowstones ran short of the next item in priority order. */
        WAITING_FOR_GLOWSTONES,
        /** An item was not on the shelf; the others were handled. */
        ITEM_MISSING,
        /** A read or a payment could not be verified. */
        UNVERIFIED
    }

    record Result(Outcome outcome, String reason) {
    }

    record Card(PointData icon, boolean soldOut) {
    }

    /** Buy dialog reads; a total of {@code null} was unreadable. */
    record Dialog(String title, Integer total) {
    }

    interface Host {
        /** Finds the item's card, scrolling the shelf if needed, or returns {@code null}. */
        Card findCard(LabyrinthShopItem item);

        /** Glowstones on the shop page, or {@code null} when the page or number is not readable. */
        Integer readBalance();

        void openBuyDialog(Card card);

        Dialog readBuyDialog();

        void raiseToMaximum();

        void raiseByOne();

        void pay();

        void sleep(long millis);

        void info(String message);

        void bought(LabyrinthShopItem item, int quantity);
    }

    static Result run(Host host) {
        String missing = "";
        for (LabyrinthShopItem item : LabyrinthShopItem.values()) {
            Card card = host.findCard(item);
            if (card == null) {
                host.info(item.displayName() + " was not found in the Labyrinth Shop.");
                missing += (missing.isEmpty() ? "" : ", ") + item.displayName();
                continue;
            }
            if (card.soldOut()) {
                host.info(item.displayName() + " is sold out for this week.");
                continue;
            }
            Result stopped = buy(host, item, card);
            if (stopped != null) {
                return stopped;
            }
        }
        return missing.isEmpty()
                ? new Result(Outcome.WEEK_COMPLETE, "Every listed item is sold out for this week")
                : new Result(Outcome.ITEM_MISSING, "Not found in the shop: " + missing);
    }

    /** Returns {@code null} when the item is sold out afterwards and the next one may follow. */
    private static Result buy(Host host, LabyrinthShopItem item, Card card) {
        Card current = card;
        for (int purchase = 1; purchase <= item.weeklyLimit(); purchase++) {
            Result stopped = buyAffordable(host, item, current);
            if (stopped != null) {
                return stopped;
            }
            current = host.findCard(item);
            if (current == null) {
                return unverified(item.displayName() + " was not found again after its purchase");
            }
            if (current.soldOut()) {
                return null;
            }
        }
        return unverified(item.displayName() + " is not sold out after its weekly limit was bought");
    }

    /** Returns {@code null} after one confirmed payment. */
    private static Result buyAffordable(Host host, LabyrinthShopItem item, Card card) {
        Integer balance = host.readBalance();
        if (balance == null) {
            return unverified("Glowstone balance was not readable before buying " + item.displayName());
        }
        int affordable = Math.min(item.weeklyLimit(), balance / item.price());
        if (affordable == 0) {
            return new Result(Outcome.WAITING_FOR_GLOWSTONES, item.displayName() + " costs " + item.price()
                    + " and the balance is " + balance);
        }

        host.openBuyDialog(card);
        Dialog dialog = awaitDialog(host, item, item.price(), item.price());
        if (!accepts(dialog, item, item.price(), item.price())) {
            return refuse(item, dialog, "one at " + item.price());
        }
        int highestTotal = affordable * item.price();
        if (affordable > 1) {
            if (affordable == item.weeklyLimit()) {
                host.raiseToMaximum();
            } else {
                for (int step = 1; step < affordable; step++) {
                    host.raiseByOne();
                }
            }
            // Wait for the total to rise. One left this week keeps the single price, which is valid too.
            dialog = awaitDialog(host, item, 2 * item.price(), highestTotal);
            if (!accepts(dialog, item, item.price(), highestTotal)) {
                return refuse(item, dialog, "at most " + affordable + " for " + highestTotal);
            }
        }

        int total = dialog.total();
        int quantity = total / item.price();
        host.info("Buying " + quantity + " " + item.displayName() + " for " + total
                + " Glowstones. Balance before " + balance + ".");
        host.pay();
        Integer after = awaitBalance(host, balance - total);
        if (after == null || after != balance - total) {
            return unverified("Payment of " + total + " for " + quantity + " " + item.displayName()
                    + " was not confirmed; balance was " + balance + " and now reads " + after);
        }
        host.bought(item, quantity);
        host.info("Bought " + quantity + " " + item.displayName() + ". Balance now " + after + ".");
        return null;
    }

    private static Dialog awaitDialog(Host host, LabyrinthShopItem item, int lowest, int highest) {
        Dialog dialog = null;
        for (int check = 1; check <= DIALOG_CHECKS; check++) {
            host.sleep(CHECK_MS);
            dialog = host.readBuyDialog();
            if (accepts(dialog, item, lowest, highest)) {
                return dialog;
            }
        }
        return dialog;
    }

    private static boolean accepts(Dialog dialog, LabyrinthShopItem item, int lowest, int highest) {
        return dialog != null && item.isNamed(dialog.title()) && dialog.total() != null
                && dialog.total() >= lowest && dialog.total() <= highest
                && dialog.total() % item.price() == 0;
    }

    private static Integer awaitBalance(Host host, int expected) {
        Integer balance = null;
        for (int check = 1; check <= BALANCE_CHECKS; check++) {
            host.sleep(CHECK_MS);
            balance = host.readBalance();
            if (balance != null && balance == expected) {
                return balance;
            }
        }
        return balance;
    }

    private static Result refuse(LabyrinthShopItem item, Dialog dialog, String expected) {
        return unverified("Buy dialog did not match " + item.displayName() + ", " + expected
                + "; read " + dialog + ". Nothing was paid for it");
    }

    private static Result unverified(String reason) {
        return new Result(Outcome.UNVERIFIED, reason);
    }

    /**
     * The shop restocks with the weekly reset. Missing Glowstones can arrive
     * with the next day's Labyrinth run. Only a complete week waits a week.
     */
    static LocalDateTime nextVisit(Outcome outcome, LocalDateTime now, LocalDateTime dailyReset,
            LocalDateTime weeklyReset, boolean repeatedFailure) {
        LocalDateTime tomorrow = dailyReset.plusMinutes(RESET_SETTLE_MINUTES);
        return switch (outcome) {
            case WEEK_COMPLETE -> weeklyReset.plusMinutes(RESET_SETTLE_MINUTES);
            case WAITING_FOR_GLOWSTONES, ITEM_MISSING -> tomorrow;
            case UNVERIFIED -> repeatedFailure ? tomorrow : now.plusMinutes(FIRST_RETRY_MINUTES);
        };
    }
}
