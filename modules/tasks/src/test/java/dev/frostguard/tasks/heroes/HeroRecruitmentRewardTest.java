package dev.frostguard.tasks.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HeroRecruitmentRewardTest {

    @Test
    void backsOutOfTheHeroRevealAndTheRewardsOverlay() {
        FakeScreen screen = new FakeScreen(2, 2);

        assertEquals(HeroRecruitmentReward.Outcome.RETURNED, HeroRecruitmentReward.dismiss(screen));
        assertEquals(2, screen.backs);
    }

    @Test
    void waitsForTheClaimToOpenBeforePressingBack() {
        FakeScreen screen = new FakeScreen(1, 4);

        assertEquals(HeroRecruitmentReward.Outcome.RETURNED, HeroRecruitmentReward.dismiss(screen));
        assertEquals(1, screen.backs);
    }

    @Test
    void neverPressesBackWhenTheClaimDidNotOpen() {
        FakeScreen screen = new FakeScreen(0, 0);

        assertEquals(HeroRecruitmentReward.Outcome.NOT_OPENED, HeroRecruitmentReward.dismiss(screen));
        assertEquals(0, screen.backs);
    }

    @Test
    void stopsAfterBoundedBacks() {
        FakeScreen screen = new FakeScreen(20, 1);

        assertEquals(HeroRecruitmentReward.Outcome.STUCK, HeroRecruitmentReward.dismiss(screen));
        assertEquals(HeroRecruitmentReward.MAX_BACKS, screen.backs);
    }

    private static final class FakeScreen implements HeroRecruitmentReward.Screen {
        private int overlays;
        private int readsBeforeOpen;
        private int backs;

        private FakeScreen(int overlays, int readsBeforeOpen) {
            this.overlays = overlays;
            this.readsBeforeOpen = readsBeforeOpen;
        }

        @Override
        public boolean recruitmentVisible() {
            if (readsBeforeOpen > 0) {
                readsBeforeOpen--;
                return true;
            }
            return overlays == 0;
        }

        @Override
        public void pressBack() {
            if (overlays == 0 || readsBeforeOpen > 0) {
                throw new AssertionError("Back pressed on the recruitment screen");
            }
            backs++;
            overlays--;
        }

        @Override
        public void pause(long millis) {
        }
    }
}
