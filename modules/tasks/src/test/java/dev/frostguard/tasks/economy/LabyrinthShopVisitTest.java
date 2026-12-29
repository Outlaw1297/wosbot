package dev.frostguard.tasks.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.tasks.economy.LabyrinthShopVisit.Card;
import dev.frostguard.tasks.economy.LabyrinthShopVisit.Dialog;
import dev.frostguard.tasks.economy.LabyrinthShopVisit.Outcome;

class LabyrinthShopVisitTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 27, 18, 0);
    private static final LocalDateTime DAILY = LocalDateTime.of(2026, 12, 28, 17, 0);
    private static final LocalDateTime WEEKLY = LocalDateTime.of(2027, 1, 3, 17, 0);

    @Test
    void buysTheWholeListInPriorityOrder() {
        FakeShop shop = new FakeShop(114_364);

        assertEquals(Outcome.WEEK_COMPLETE, LabyrinthShopVisit.run(shop).outcome());
        assertEquals(List.of("MITHRIL x1", "REFINED_FIRE_CRYSTAL x3", "MYTHIC_GENERAL_HERO_SHARD x5"),
                shop.purchases);
        assertEquals(104_864, shop.balance);
    }

    @Test
    void paysNothingWhenEverythingIsSoldOut() {
        FakeShop shop = new FakeShop(104_864);
        shop.stock.replaceAll((item, left) -> 0);

        assertEquals(Outcome.WEEK_COMPLETE, LabyrinthShopVisit.run(shop).outcome());
        assertEquals(0, shop.payments);
    }

    @Test
    void spendsWhatIsAffordableFromTheTopAndWaitsForTheRest() {
        FakeShop shop = new FakeShop(5_700);

        assertEquals(Outcome.WAITING_FOR_GLOWSTONES, LabyrinthShopVisit.run(shop).outcome());
        assertEquals(List.of("MITHRIL x1", "REFINED_FIRE_CRYSTAL x2"), shop.purchases);
        assertEquals(200, shop.balance);
    }

    @Test
    void doesNotSpendOnALowerPriorityItemWhileMithrilIsUnaffordable() {
        FakeShop shop = new FakeShop(2_499);

        assertEquals(Outcome.WAITING_FOR_GLOWSTONES, LabyrinthShopVisit.run(shop).outcome());
        assertEquals(0, shop.payments);
    }

    @Test
    void finishesAnItemThatWasPartlyBoughtEarlierThisWeek() {
        FakeShop shop = new FakeShop(50_000);
        shop.stock.put(LabyrinthShopItem.REFINED_FIRE_CRYSTAL, 1);
        shop.stock.put(LabyrinthShopItem.MYTHIC_GENERAL_HERO_SHARD, 2);

        assertEquals(Outcome.WEEK_COMPLETE, LabyrinthShopVisit.run(shop).outcome());
        assertEquals(List.of("MITHRIL x1", "REFINED_FIRE_CRYSTAL x1", "MYTHIC_GENERAL_HERO_SHARD x2"),
                shop.purchases);
    }

    @Test
    void refusesADialogForAnotherItem() {
        FakeShop shop = new FakeShop(114_364);
        shop.title = "Fire Crystal";

        assertEquals(Outcome.UNVERIFIED, LabyrinthShopVisit.run(shop).outcome());
        assertEquals(0, shop.payments);
    }

    @Test
    void refusesAChangedPrice() {
        FakeShop shop = new FakeShop(114_364);
        shop.surcharge = 100;

        assertEquals(Outcome.UNVERIFIED, LabyrinthShopVisit.run(shop).outcome());
        assertEquals(0, shop.payments);
    }

    @Test
    void refusesAnUnreadableTotalOrBalance() {
        FakeShop noTotal = new FakeShop(114_364);
        noTotal.totalReadable = false;
        FakeShop noBalance = new FakeShop(114_364);
        noBalance.balanceReadable = false;

        assertEquals(Outcome.UNVERIFIED, LabyrinthShopVisit.run(noTotal).outcome());
        assertEquals(Outcome.UNVERIFIED, LabyrinthShopVisit.run(noBalance).outcome());
        assertEquals(0, noTotal.payments + noBalance.payments);
    }

    @Test
    void buysNothingMoreAfterAPaymentThatDidNotChangeTheBalance() {
        FakeShop shop = new FakeShop(114_364);
        shop.paymentWorks = false;

        assertEquals(Outcome.UNVERIFIED, LabyrinthShopVisit.run(shop).outcome());
        assertEquals(1, shop.payments);
        assertEquals(List.of(), shop.purchases);
    }

    @Test
    void aMissingItemDoesNotBlockTheOthersOrCompleteTheWeek() {
        FakeShop shop = new FakeShop(114_364);
        shop.stock.remove(LabyrinthShopItem.MITHRIL);

        assertEquals(Outcome.ITEM_MISSING, LabyrinthShopVisit.run(shop).outcome());
        assertEquals(List.of("REFINED_FIRE_CRYSTAL x3", "MYTHIC_GENERAL_HERO_SHARD x5"), shop.purchases);
    }

    @Test
    void onlyACompleteWeekWaitsForTheWeeklyReset() {
        assertEquals(WEEKLY.plusMinutes(1), next(Outcome.WEEK_COMPLETE, false));
        assertEquals(DAILY.plusMinutes(1), next(Outcome.WAITING_FOR_GLOWSTONES, false));
        assertEquals(DAILY.plusMinutes(1), next(Outcome.ITEM_MISSING, false));
        assertEquals(NOW.plusMinutes(30), next(Outcome.UNVERIFIED, false));
        assertEquals(DAILY.plusMinutes(1), next(Outcome.UNVERIFIED, true));
    }

    @Test
    void namesTolerateMisreadLettersButNotAnotherItem() {
        assertTrue(LabyrinthShopItem.MITHRIL.isNamed("Mithrii"));
        assertTrue(LabyrinthShopItem.REFINED_FIRE_CRYSTAL.isNamed("Refined Fire Crysta"));
        assertFalse(LabyrinthShopItem.REFINED_FIRE_CRYSTAL.isNamed("Fire Crystal"));
        assertFalse(LabyrinthShopItem.MYTHIC_GENERAL_HERO_SHARD.isNamed("Epic General Hero Shard"));
        assertFalse(LabyrinthShopItem.MITHRIL.isNamed(""));
        assertFalse(LabyrinthShopItem.MITHRIL.isNamed(null));
    }

    private static LocalDateTime next(Outcome outcome, boolean repeatedFailure) {
        return LabyrinthShopVisit.nextVisit(outcome, NOW, DAILY, WEEKLY, repeatedFailure);
    }

    /** Behaves like the live shop: a dialog opens at one and is capped by the remaining limit. */
    private static final class FakeShop implements LabyrinthShopVisit.Host {
        private final Map<LabyrinthShopItem, Integer> stock = new EnumMap<>(LabyrinthShopItem.class);
        private final List<String> purchases = new ArrayList<>();
        private int balance;
        private int payments;
        private int quantity;
        private int surcharge;
        private String title;
        private boolean totalReadable = true;
        private boolean balanceReadable = true;
        private boolean paymentWorks = true;
        private LabyrinthShopItem open;

        private FakeShop(int balance) {
            this.balance = balance;
            for (LabyrinthShopItem item : LabyrinthShopItem.values()) {
                stock.put(item, item.weeklyLimit());
            }
        }

        @Override
        public Card findCard(LabyrinthShopItem item) {
            Integer left = stock.get(item);
            return left == null ? null : new Card(new PointData(100, 100 + item.ordinal()), left == 0);
        }

        @Override
        public Integer readBalance() {
            return balanceReadable && open == null ? balance : null;
        }

        @Override
        public void openBuyDialog(Card card) {
            open = LabyrinthShopItem.values()[card.icon().getY() - 100];
            quantity = 1;
        }

        @Override
        public Dialog readBuyDialog() {
            return new Dialog(title == null ? open.displayName() : title,
                    totalReadable ? quantity * (open.price() + surcharge) : null);
        }

        @Override
        public void raiseToMaximum() {
            quantity = stock.get(open);
        }

        @Override
        public void raiseByOne() {
            quantity = Math.min(quantity + 1, stock.get(open));
        }

        @Override
        public void pay() {
            payments++;
            if (paymentWorks) {
                balance -= quantity * open.price();
                stock.merge(open, -quantity, Integer::sum);
                open = null;
            }
        }

        @Override
        public void sleep(long millis) {
            // The fake shop changes at once.
        }

        @Override
        public void info(String message) {
            // Messages are not part of the decision.
        }

        @Override
        public void bought(LabyrinthShopItem item, int bought) {
            purchases.add(item + " x" + bought);
        }
    }
}
