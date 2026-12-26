package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.nav.ShopTab;

class ShopNavigatorTest {

    @Test
    void tapsTheLabyrinthLabelWhereItIsSeen() {
        FakeInteractions fake = new FakeInteractions(ShopTab.MYSTERY_SHOP);
        fake.labelSeenAfterSwipes = 2;

        assertTrue(new ShopNavigator(fake).navigateTo(ShopTab.LABYRINTH_SHOP));
        assertEquals(List.of(ShopNavigator.SwipeDirection.LATER,
                ShopNavigator.SwipeDirection.LATER), fake.swipes);
        assertTrue(fake.gestures.stream().allMatch(
                gesture -> gesture.durationMs() >= ShopNavigator.LABEL_SEARCH_DRAG_MS));
        assertEquals(new PointData(444, 1248), fake.tappedLabel);
        assertEquals(-1, fake.tappedSlot);
    }

    @Test
    void searchesBackWhenTheLabyrinthTabWasPassedUnseen() {
        int reach = ShopTab.values().length;
        FakeInteractions fake = new FakeInteractions(ShopTab.MYSTERY_SHOP);
        fake.labelSeenAfterSwipes = reach + 1;

        assertTrue(new ShopNavigator(fake).navigateTo(ShopTab.LABYRINTH_SHOP));
        assertEquals(ShopNavigator.SwipeDirection.LATER, fake.swipes.get(reach - 1));
        assertEquals(ShopNavigator.SwipeDirection.EARLIER, fake.swipes.get(reach));
        assertEquals(new PointData(350, 1240), fake.gestures.get(reach).from());
        assertEquals(new PointData(600, 1240), fake.gestures.get(reach).to());
        assertEquals(new PointData(444, 1248), fake.tappedLabel);
    }

    @Test
    void stopsWithoutATapWhenTheLabyrinthLabelNeverAppears() {
        FakeInteractions fake = new FakeInteractions(ShopTab.MYSTERY_SHOP);

        assertFalse(new ShopNavigator(fake).navigateTo(ShopTab.LABYRINTH_SHOP));
        assertEquals(2 * ShopTab.values().length, fake.swipes.size());
        assertEquals(null, fake.tappedLabel);
        assertEquals(-1, fake.tappedSlot);
    }

    @Test
    void selectsNomadicMerchantFromFreshViewportWithoutSwiping() {
        FakeInteractions fake = new FakeInteractions(ShopTab.MYSTERY_SHOP);

        assertTrue(new ShopNavigator(fake).navigateTo(ShopTab.NOMADIC_MERCHANT));
        assertEquals(List.of(), fake.swipes);
        assertEquals(1, fake.tappedSlot);
    }

    @Test
    void reReadsEveryPageUntilFoundryIsVisible() {
        FakeInteractions fake = new FakeInteractions(
                ShopTab.MYSTERY_SHOP, ShopTab.VIP_SHOP, ShopTab.STATE_OF_POWER_SHOP);

        assertTrue(new ShopNavigator(fake).navigateTo(ShopTab.FOUNDRY_SHOP));
        assertEquals(List.of(ShopNavigator.SwipeDirection.LATER,
                ShopNavigator.SwipeDirection.LATER), fake.swipes);
        assertEquals(1, fake.tappedSlot);
    }

    @Test
    void selectsCanyonFromTheConfirmedGemEndAnchor() {
        FakeInteractions fake = FakeInteractions.withRightObservations(
                new ShopTab[] { ShopTab.MYSTERY_SHOP, ShopTab.VIP_SHOP },
                new ShopTab[] { null, ShopTab.GEM_SHOP });

        assertTrue(new ShopNavigator(fake).navigateTo(ShopTab.CANYON_SHOP));
        assertEquals(List.of(ShopNavigator.SwipeDirection.LATER,
                ShopNavigator.SwipeDirection.LATER), fake.swipes);
        assertEquals(2, fake.tappedSlotFromRight);
        assertEquals(-1, fake.tappedSlot);
    }

    @Test
    void computesAllTrailingSlotsFromTheGemAnchor() {
        assertTrue(ShopNavigator.usesRightEndAnchor(ShopTab.CANYON_SHOP));
        assertTrue(ShopNavigator.usesRightEndAnchor(ShopTab.SKIN_SHOP));
        assertTrue(ShopNavigator.usesRightEndAnchor(ShopTab.GEM_SHOP));
        assertFalse(ShopNavigator.usesRightEndAnchor(ShopTab.FOUNDRY_SHOP));
        assertEquals(2, ShopNavigator.visibleSlotFromRight(ShopTab.GEM_SHOP, ShopTab.CANYON_SHOP));
        assertEquals(1, ShopNavigator.visibleSlotFromRight(ShopTab.GEM_SHOP, ShopTab.SKIN_SHOP));
        assertEquals(0, ShopNavigator.visibleSlotFromRight(ShopTab.GEM_SHOP, ShopTab.GEM_SHOP));
    }

    @Test
    void reversesWhenAForwardSwipeMovesPastTheTarget() {
        FakeInteractions fake = new FakeInteractions(
                ShopTab.MYSTERY_SHOP, ShopTab.STATE_OF_POWER_SHOP, ShopTab.VIP_SHOP);

        assertTrue(new ShopNavigator(fake).navigateTo(ShopTab.ALLIANCE_CHAMPIONSHIP_SHOP));
        assertEquals(List.of(ShopNavigator.SwipeDirection.LATER,
                ShopNavigator.SwipeDirection.EARLIER), fake.swipes);
        assertEquals(new PointData(350, 1240), fake.gestures.get(1).from());
        assertEquals(new PointData(600, 1240), fake.gestures.get(1).to());
        assertEquals(1, fake.tappedSlot);
    }

    @Test
    void failsWithoutClickingWhenViewportDoesNotMove() {
        FakeInteractions fake = new FakeInteractions(ShopTab.MYSTERY_SHOP, ShopTab.MYSTERY_SHOP);

        assertFalse(new ShopNavigator(fake).navigateTo(ShopTab.GEM_SHOP));
        assertEquals(-1, fake.tappedSlot);
    }

    @Test
    void failsWithoutClickingWhenOcrBecomesUnreadable() {
        FakeInteractions fake = new FakeInteractions(ShopTab.MYSTERY_SHOP, null);

        assertFalse(new ShopNavigator(fake).navigateTo(ShopTab.GEM_SHOP));
        assertEquals(-1, fake.tappedSlot);
    }

    @Test
    void rejectsUnexpectedInitialViewport() {
        FakeInteractions fake = new FakeInteractions(ShopTab.VIP_SHOP);

        assertFalse(new ShopNavigator(fake).navigateTo(ShopTab.VIP_SHOP));
        assertEquals(-1, fake.tappedSlot);
    }

    @Test
    void boundsOscillatingNavigation() {
        ShopTab[] observations = new ShopTab[ShopNavigator.MAX_SWIPE_ATTEMPTS + 1];
        observations[0] = ShopTab.MYSTERY_SHOP;
        for (int index = 1; index < observations.length; index++) {
            observations[index] = index % 2 == 1 ? ShopTab.CANYON_SHOP : ShopTab.MYSTERY_SHOP;
        }
        FakeInteractions fake = new FakeInteractions(observations);

        assertFalse(new ShopNavigator(fake).navigateTo(ShopTab.ALLIANCE_CHAMPIONSHIP_SHOP));
        assertEquals(ShopNavigator.MAX_SWIPE_ATTEMPTS, fake.swipes.size());
        assertEquals(-1, fake.tappedSlot);
    }

    private static final class FakeInteractions implements ShopNavigator.Interactions {
        private final Deque<Optional<ShopTab>> observations = new ArrayDeque<>();
        private final Deque<Optional<ShopTab>> rightObservations = new ArrayDeque<>();
        private final List<ShopNavigator.SwipeDirection> swipes = new ArrayList<>();
        private final List<ShopSwipeCalibration.Gesture> gestures = new ArrayList<>();
        private int tappedSlot = -1;
        private int tappedSlotFromRight = -1;
        private int labelSeenAfterSwipes = Integer.MAX_VALUE;
        private PointData tappedLabel;

        private FakeInteractions(ShopTab... tabs) {
            Arrays.stream(tabs)
                    .map(Optional::ofNullable)
                    .forEach(observations::addLast);
        }

        private static FakeInteractions withRightObservations(
                ShopTab[] leftTabs, ShopTab[] rightTabs) {
            FakeInteractions fake = new FakeInteractions(leftTabs);
            Arrays.stream(rightTabs)
                    .map(Optional::ofNullable)
                    .forEach(fake.rightObservations::addLast);
            return fake;
        }

        @Override
        public boolean openShop() {
            return true;
        }

        @Override
        public Optional<ShopTab> readLeftmostTab(boolean initialViewport) {
            return observations.isEmpty() ? Optional.empty() : observations.removeFirst();
        }

        @Override
        public Optional<ShopTab> readRightmostTab() {
            return rightObservations.isEmpty() ? Optional.empty() : rightObservations.removeFirst();
        }

        @Override
        public boolean swipe(ShopNavigator.SwipeDirection direction,
                ShopSwipeCalibration.Gesture gesture) {
            swipes.add(direction);
            gestures.add(gesture);
            return true;
        }

        @Override
        public boolean canFindLabel(ShopTab tab) {
            return tab == ShopTab.LABYRINTH_SHOP;
        }

        @Override
        public Optional<PointData> findLabel(ShopTab tab) {
            return swipes.size() >= labelSeenAfterSwipes
                    ? Optional.of(new PointData(444, 1248)) : Optional.empty();
        }

        @Override
        public void tapLabel(PointData label) {
            tappedLabel = label;
        }

        @Override
        public void tapSlot(int visibleSlot) {
            tappedSlot = visibleSlot;
        }

        @Override
        public void tapSlotFromRight(int visibleSlotFromRight) {
            tappedSlotFromRight = visibleSlotFromRight;
        }
    }
}
