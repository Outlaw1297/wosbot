package dev.frostguard.tasks.combat;

import java.util.function.BooleanSupplier;

/**
 * Goes through the open rallies until one takes a march. The game refuses a join when the rally is
 * full, the march would arrive late, or the troops exceed the size limit. A refused rally stays in
 * the list, so the next check starts behind it instead of trying it again.
 */
final class BearTrapJoinScan {

    static final int MAX_TRIES = 3;

    interface WarScreen {
        /** Number of rallies with an active join button; 0 when the list is not visible. */
        int openRallies();

        /** Taps the rally's join button. Returns false when the formation screen does not open. */
        boolean openFormation(int index);

        /** Selects the formation and deploys. Returns false when no march left. */
        boolean send();

        /** Leaves a message or the formation screen, back towards the rally list. */
        void backOut();
    }

    private int refused;

    boolean joinOne(WarScreen screen) {
        for (int tries = 0; tries < MAX_TRIES; tries++) {
            int open = screen.openRallies();
            if (tries >= open) {
                return false;
            }
            if (screen.openFormation(refused % open) && screen.send()) {
                return true;
            }
            refused++;
            screen.backOut();
        }
        return false;
    }

    /**
     * True when the formation screen closed after Deploy. Every refusal keeps it open, below a short
     * message or a confirmation dialog. The second look allows for a slow change of screen.
     */
    static boolean marchLeft(BooleanSupplier deployVisible, Runnable waitForScreen, Runnable keepEvidence) {
        waitForScreen.run();
        if (!deployVisible.getAsBoolean()) {
            return true;
        }
        keepEvidence.run();
        waitForScreen.run();
        return !deployVisible.getAsBoolean();
    }
}
