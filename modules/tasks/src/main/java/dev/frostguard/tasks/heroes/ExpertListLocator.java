package dev.frostguard.tasks.heroes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure helpers for Expert List portrait identity.
 *
 * <p>Accounts acquire experts in different orders, so grid slot hints are
 * example-only (2026-12-03 frame) for logging. A portrait template match
 * authorizes selection; carousel order comes from live on-screen positions.
 */
final class ExpertListLocator {

    private ExpertListLocator() {
    }

    enum Expert {
        CYRILLE(1),
        AGNES(2),
        ROMULUS(3),
        HOLGER(4),
        FABIAN(5),
        BALDUR(6);

        private final int slotHint;

        Expert(int slotHint) {
            this.slotHint = slotHint;
        }

        int slotHint() {
            return slotHint;
        }
    }

    static Integer preferredSlotHint(Expert expert) {
        return expert == null ? null : expert.slotHint();
    }

    /**
     * Orders discovered experts by on-screen grid position so carousel
     * navigation follows the list layout rather than template scan order.
     */
    static <T> List<T> orderByGridPosition(
            List<T> experts,
            java.util.function.ToIntFunction<T> xOf,
            java.util.function.ToIntFunction<T> yOf) {
        List<T> ordered = new ArrayList<>(experts);
        ordered.sort(Comparator
                .comparingInt(yOf)
                .thenComparingInt(xOf));
        return ordered;
    }

    /** True when point B is farther right/down than A in reading order. */
    static boolean isLaterInGrid(int ax, int ay, int bx, int by) {
        if (by != ay) {
            return by > ay;
        }
        return bx > ax;
    }
}
