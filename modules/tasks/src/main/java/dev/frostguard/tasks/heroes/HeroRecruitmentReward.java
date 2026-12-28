package dev.frostguard.tasks.heroes;

/**
 * Closes the screens that follow a recruitment or Points Chest claim.
 *
 * <p>A claim plays a chest animation, may reveal a hero, and ends on a rewards
 * overlay. That overlay carries a Recruit once button that spends a key, so
 * Back is used instead of a tap. Back is pressed only while the recruitment
 * screen is not showing, because Back on that screen leaves it.</p>
 */
final class HeroRecruitmentReward {

    interface Screen {
        boolean recruitmentVisible();

        void pressBack();

        void pause(long millis);
    }

    enum Outcome {
        RETURNED,
        NOT_OPENED,
        STUCK
    }

    static final int OPEN_POLLS = 8;
    static final int MAX_BACKS = 5;
    static final int RETURN_POLLS = 3;
    static final long POLL_MS = 500;
    static final long SETTLE_MS = 800;

    private HeroRecruitmentReward() {
    }

    static Outcome dismiss(Screen screen) {
        boolean opened = false;
        for (int poll = 0; poll < OPEN_POLLS && !opened; poll++) {
            screen.pause(POLL_MS);
            opened = !screen.recruitmentVisible();
        }
        if (!opened) {
            return Outcome.NOT_OPENED;
        }
        screen.pause(SETTLE_MS);
        for (int back = 0; back < MAX_BACKS; back++) {
            if (screen.recruitmentVisible()) {
                return Outcome.RETURNED;
            }
            screen.pressBack();
            for (int poll = 0; poll < RETURN_POLLS; poll++) {
                screen.pause(POLL_MS);
                if (screen.recruitmentVisible()) {
                    return Outcome.RETURNED;
                }
            }
        }
        return Outcome.STUCK;
    }
}
