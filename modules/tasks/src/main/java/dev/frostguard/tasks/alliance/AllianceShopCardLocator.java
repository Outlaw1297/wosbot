package dev.frostguard.tasks.alliance;

import dev.frostguard.api.configs.AllianceShopItemEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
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

    /** Cards fully visible without scrolling: three rows of three. */
    static final int VISIBLE_CARDS = 9;

    /**
     * Item icons are crops of live shop tiles (2026-12-16). They score 99-100 on
     * their own available card, 79-81 on the same card greyed out as sold out, and
     * at most 51 on any other card, so 70 keeps sold-out cards identifiable for the
     * sold-out check while leaving a wide margin over other items.
     */
    static final int ITEM_ICON_THRESHOLD = 70;

    private static final int GRID_START_X = 27;
    private static final int GRID_START_Y = 192;
    private static final int CARD_WIDTH = 215;
    private static final int CARD_HEIGHT = 266;
    private static final int SPACING_X = 5;
    private static final int SPACING_Y = 19;
    private static final int CARDS_PER_ROW = 3;
    /** The expert discount banner pushes the whole grid down. */
    private static final int EXPERT_BANNER_OFFSET_Y = 121;

    /** Upper icon band where VIP packs paint the 10 / 100 denomination. */
    private static final int DENOMINATION_OFFSET_X = 55;
    private static final int DENOMINATION_OFFSET_Y = 35;
    private static final int DENOMINATION_WIDTH = 105;
    private static final int DENOMINATION_HEIGHT = 55;

    // VIP pack labels are matched as images: Linux Tesseract read the "100"
    // label as "00". Each label scores 99-100 on its own pack (a sold-out 100
    // pack included). The 100 label scores 66 on a 10 pack, but the 10 label
    // scores 90-91 on a 100 pack because it matches the first two digits, so
    // the 100 label is checked first.
    static final int VIP_LABEL_THRESHOLD = 95;

    private AllianceShopCardLocator() {
    }

    static AreaData itemArea(int cardNumber, boolean expertUnlocked) {
        return cardArea(cardNumber, expertUnlocked, 0, 0, CARD_WIDTH, CARD_HEIGHT);
    }

    static AreaData vipDenominationArea(int cardNumber, boolean expertUnlocked) {
        return cardArea(cardNumber, expertUnlocked,
                DENOMINATION_OFFSET_X, DENOMINATION_OFFSET_Y, DENOMINATION_WIDTH, DENOMINATION_HEIGHT);
    }

    static AreaData shifted(AreaData area, int offsetY) {
        return AreaData.of(area.topLeft().getX(), area.topLeft().getY() + offsetY,
                area.bottomRight().getX(), area.bottomRight().getY() + offsetY);
    }

    static AreaData cardArea(int cardNumber, boolean expertUnlocked,
                             int offsetX, int offsetY, int width, int height) {
        if (cardNumber < 1 || cardNumber > VISIBLE_CARDS) {
            throw new IllegalArgumentException("Card number must be between 1 and " + VISIBLE_CARDS);
        }
        int row = (cardNumber - 1) / CARDS_PER_ROW;
        int col = (cardNumber - 1) % CARDS_PER_ROW;
        int x1 = GRID_START_X + col * (CARD_WIDTH + SPACING_X) + offsetX;
        int y1 = GRID_START_Y + (expertUnlocked ? EXPERT_BANNER_OFFSET_Y : 0)
                + row * (CARD_HEIGHT + SPACING_Y) + offsetY;
        return new AreaData(new PointData(x1, y1), new PointData(x1 + width, y1 + height));
    }

    /**
     * Weekly-grid slot seen on two accounts' Week tabs (2026-11-30 and 2026-12-16),
     * used only to search the likely card first. Never used as sole identity: the
     * older fixed slots were one card off and bought the neighbouring item.
     */
    static Integer preferredCardHint(AllianceShopItemEnum item) {
        return switch (item) {
            case SCENE_FRAGMENTS -> 1;
            case MYTHIC_HERO_SHARDS -> 2;
            case PET_FOOD -> 3;
            case PET_CHEST -> 4;
            case TRANSFER_PASS -> 5;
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
     * Accepts a denomination only when it exactly matches the requested VIP
     * pack size. Rejects null and near-miss values such as 1 or 110.
     */
    static boolean vipDenominationMatches(Integer denomination, AllianceShopItemEnum item) {
        Integer expected = expectedVipDenomination(item);
        return expected != null && denomination != null && denomination.equals(expected);
    }

    /** The 100 label wins because the 10 label also matches inside "100". */
    static Integer vipDenominationFromLabels(boolean hundredLabel, boolean tenLabel) {
        if (hundredLabel) {
            return 100;
        }
        return tenLabel ? 10 : null;
    }
}
