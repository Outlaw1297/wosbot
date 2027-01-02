package dev.frostguard.tasks.combat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.function.BooleanSupplier;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.color.PixelStats;

/**
 * Goes through the open rallies until one takes a march. The game refuses a join when the rally is
 * full, the march would arrive late, or the troops exceed the size limit. A refused rally stays in
 * the list, so the screen has to leave it out of the next look.
 */
final class BearTrapJoinScan {

    static final int MAX_TRIES = 3;

    /** Title and close button of the dialog the game shows before it sends a march that will be late. */
    static final AreaData WARNING_TITLE = AreaData.of(180, 400, 540, 520);
    static final AreaData WARNING_CLOSE = AreaData.of(624, 434, 648, 458);
    static final int WARNING_THRESHOLD = 85;

    /** Part of the War screen in which the rallies scroll. */
    static final AreaData RALLY_LIST = AreaData.of(110, 200, 610, 1110);
    /**
     * Solo and Events tabs of the War list. The rally detail page paints the same
     * strip as the red Rally banner, and a join '+' that misses the formation
     * often opens that detail page.
     */
    static final AreaData WAR_TAB_BAR = AreaData.of(240, 88, 630, 138);
    static final Color WAR_TAB_BLUE = new Color(107, 159, 216);
    static final Color RALLY_DETAIL_BANNER = new Color(162, 81, 76);
    static final int WAR_CHROME_PIXEL_MIN = 5_000;
    static final int WAR_CHROME_TOLERANCE = 25;
    /** One and a half rally cards, so that a scrolled list never looks like the one before. */
    static final PointData SCROLL_FROM = new PointData(210, 960);
    static final PointData SCROLL_TO = new PointData(210, 350);
    static final int MAX_SCROLLS = 6;

    private static final int COLOR_STEP = 40;

    enum Sent { LEFT, REFUSED, FORMATION_UNAVAILABLE }

    interface WarScreen<R> {
        /** The first rally with an active join button that has not refused a march, or null. */
        R nextOpen();

        /** Taps the rally's join button. Returns false when the formation screen does not open. */
        boolean openFormation(R rally);

        /** Selects the next formation and deploys. */
        Sent send();

        void refused(R rally);

        /** Leaves a message, the formation screen and the rally list, so that the next look is a fresh one. */
        void backOut();
    }

    private BearTrapJoinScan() {
    }

    static <R> boolean joinOne(WarScreen<R> screen) {
        for (int tries = 0; tries < MAX_TRIES; tries++) {
            R rally = screen.nextOpen();
            if (rally == null) {
                return false;
            }
            Sent sent = screen.openFormation(rally) ? screen.send() : Sent.REFUSED;
            if (sent == Sent.LEFT) {
                return true;
            }
            if (sent == Sent.REFUSED) {
                screen.refused(rally);
            }
            screen.backOut();
        }
        return false;
    }

    /**
     * True when the formation screen closed after Deploy. Every refusal keeps it open, below a short
     * message or a dialog. It has to be gone on two looks in a row, because a dialog that is still
     * opening hides the Deploy button before its own title can be read.
     */
    static boolean marchLeft(BooleanSupplier formationOpen, Runnable waitForScreen, Runnable keepEvidence) {
        int seenOpen = 0;
        int seenGone = 0;
        while (seenOpen < 2 && seenGone < 2) {
            waitForScreen.run();
            if (formationOpen.getAsBoolean()) {
                seenGone = 0;
                if (++seenOpen == 1) {
                    keepEvidence.run();
                }
            } else {
                seenGone++;
            }
        }
        return seenGone == 2;
    }

    /** True when the War list is showing, including the Rally/Solo/Events tabs. */
    static boolean warRallyListOpen(BufferedImage frame) {
        return chromePixels(frame, WAR_TAB_BLUE) >= WAR_CHROME_PIXEL_MIN;
    }

    /** True when a rally card was opened instead of the join formation. */
    static boolean rallyDetailOpen(BufferedImage frame) {
        return chromePixels(frame, RALLY_DETAIL_BANNER) >= WAR_CHROME_PIXEL_MIN;
    }

    private static int chromePixels(BufferedImage frame, Color color) {
        if (frame == null) {
            return 0;
        }
        return PixelStats.count(frame, WAR_TAB_BAR, PixelStats.near(color, WAR_CHROME_TOLERANCE));
    }

    /** False at the end of the list: only timers and frame effects differ from the look before the swipe. */
    static boolean listMoved(BufferedImage before, BufferedImage after) {
        if (before == null || after == null
                || before.getWidth() != after.getWidth() || before.getHeight() != after.getHeight()) {
            return false;
        }
        int looked = 0;
        int changed = 0;
        for (int y = RALLY_LIST.topLeft().getY(); y < Math.min(RALLY_LIST.bottomRight().getY(), before.getHeight()); y += 6) {
            for (int x = RALLY_LIST.topLeft().getX(); x < Math.min(RALLY_LIST.bottomRight().getX(), before.getWidth()); x += 6) {
                looked++;
                if (differs(before.getRGB(x, y), after.getRGB(x, y))) {
                    changed++;
                }
            }
        }
        return changed * 5 > looked;
    }

    private static boolean differs(int first, int second) {
        for (int shift = 0; shift <= 16; shift += 8) {
            if (Math.abs((first >> shift & 0xFF) - (second >> shift & 0xFF)) > COLOR_STEP) {
                return true;
            }
        }
        return false;
    }
}
