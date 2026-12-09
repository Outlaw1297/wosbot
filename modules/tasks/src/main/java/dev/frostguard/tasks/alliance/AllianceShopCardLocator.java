package dev.frostguard.tasks.alliance;

import dev.frostguard.api.configs.AllianceShopItemEnum;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure helpers for Alliance Shop card identity.
 *
 * <p>Hardcoded slot hints only prioritize search order. A purchase candidate
 * still requires a template match, and VIP packs also require a denomination
 * OCR that matches the requested pack size because both packs share one icon.
 */
final class AllianceShopCardLocator {

    private AllianceShopCardLocator() {
    }

    /**
     * Observed weekly-grid slot preference used only to point template/OCR
     * search at the most likely card first. Never used as sole identity.
     */
    static Integer preferredCardHint(AllianceShopItemEnum item) {
        return switch (item) {
            case MYTHIC_HERO_SHARDS -> 1;
            case PET_FOOD -> 2;
            case PET_CHEST -> 3;
            case TRANSFER_PASS -> 4;
            default -> null;
        };
    }

    /**
     * Returns card indexes 1..maxCards with the preferred hint first when present.
     */
    static List<Integer> cardSearchOrder(Integer preferredHint, int maxCards) {
        List<Integer> order = new ArrayList<>(maxCards);
        if (preferredHint != null && preferredHint >= 1 && preferredHint <= maxCards) {
            order.add(preferredHint);
        }
        for (int i = 1; i <= maxCards; i++) {
            if (preferredHint == null || i != preferredHint) {
                order.add(i);
            }
        }
        return order;
    }

    /** Expected VIP pack denomination drawn on the shared VIP icon, or null. */
    static Integer expectedVipDenomination(AllianceShopItemEnum item) {
        return switch (item) {
            case VIP_XP_10 -> 10;
            case VIP_XP_100 -> 100;
            default -> null;
        };
    }

    static boolean requiresVipDenomination(AllianceShopItemEnum item) {
        return expectedVipDenomination(item) != null;
    }

    /**
     * Accepts an OCR denomination only when it exactly matches the requested
     * VIP pack size. Rejects null and near-miss values such as 1 or 110.
     */
    static boolean vipDenominationMatches(Integer ocrValue, AllianceShopItemEnum item) {
        Integer expected = expectedVipDenomination(item);
        return expected != null && ocrValue != null && ocrValue.equals(expected);
    }
}
