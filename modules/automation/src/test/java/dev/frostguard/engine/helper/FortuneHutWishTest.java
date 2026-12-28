package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;

class FortuneHutWishTest {

    private static RawImageData wish;
    private static RawImageData selected;
    private static RawImageData closed;

    @BeforeAll
    static void loadFrames() throws Exception {
        BufferedImage image = EventDialogBlockerTest.image("fortune-hut-wish-20261225.png");
        wish = EventDialogBlockerTest.rgbaFrame(image);
        // No frame of the enabled button has been captured, so recolor the disabled fill.
        for (int y = 800; y <= 885; y++) {
            for (int x = 215; x <= 505; x++) {
                if (EventDialogBlocker.near(image.getRGB(x, y), 96, 104, 114, 14)) {
                    image.setRGB(x, y, 0x3794F2);
                }
            }
        }
        selected = EventDialogBlockerTest.rgbaFrame(image);
        closed = EventDialogBlockerTest.rgbaFrame(EventDialogBlockerTest.image("gem-shop-20261221.png"));
    }

    @Test
    void readsFreeWishFromSavedFrame() {
        assertTrue(FortuneHutWish.hasPanel(wish));
        assertTrue(FortuneHutWish.isConfirmDisabled(wish));
        assertTrue(FortuneHutWish.isWishFooter(
                FortuneHutWish.recognize(wish, FortuneHutWish.FOOTER, FortuneHutWish.FOOTER_SETTINGS)));
        assertTrue(FortuneHutWish.isFree(
                FortuneHutWish.recognize(wish, FortuneHutWish.COST, FortuneHutWish.COST_SETTINGS)));
    }

    @Test
    void selectsFirstRewardAndConfirmsFreeWish() {
        ScriptedHost host = new ScriptedHost(wish, selected, closed);

        FortuneHutWish.Result result = FortuneHutWish.resolve(host);

        assertEquals(FortuneHutWish.Outcome.CONFIRMED, result.outcome());
        assertEquals(List.of(FortuneHutWish.FIRST_REWARD, FortuneHutWish.CONFIRM), host.taps);
    }

    @Test
    void leavesPaidWishUntouched() {
        ScriptedHost host = new ScriptedHost(wish);
        host.costs.add("500");

        FortuneHutWish.Result result = FortuneHutWish.resolve(host);

        assertEquals(FortuneHutWish.Outcome.NOT_FREE, result.outcome());
        assertTrue(result.blocked());
        assertTrue(host.taps.isEmpty());
    }

    @Test
    void doesNotConfirmWhenCostAppearsAfterSelection() {
        ScriptedHost host = new ScriptedHost(wish, selected);
        host.costs.add("Free");
        host.costs.add("1");

        FortuneHutWish.Result result = FortuneHutWish.resolve(host);

        assertEquals(FortuneHutWish.Outcome.NOT_FREE, result.outcome());
        assertEquals(List.of(FortuneHutWish.FIRST_REWARD), host.taps);
    }

    @Test
    void stopsWhenConfirmStaysDisabled() {
        ScriptedHost host = new ScriptedHost(wish, wish, wish);

        FortuneHutWish.Result result = FortuneHutWish.resolve(host);

        assertEquals(FortuneHutWish.Outcome.REWARD_UNSELECTED, result.outcome());
        assertEquals(List.of(FortuneHutWish.FIRST_REWARD, FortuneHutWish.FIRST_REWARD), host.taps);
    }

    @Test
    void reportsWishThatStaysOpenAfterConfirming() {
        ScriptedHost host = new ScriptedHost(wish, selected, selected);

        FortuneHutWish.Result result = FortuneHutWish.resolve(host);

        assertEquals(FortuneHutWish.Outcome.STILL_OPEN, result.outcome());
        assertTrue(result.blocked());
    }

    @Test
    void ignoresOtherScreens() {
        ScriptedHost host = new ScriptedHost(closed);

        FortuneHutWish.Result result = FortuneHutWish.resolve(host);

        assertEquals(FortuneHutWish.Outcome.ABSENT, result.outcome());
        assertFalse(result.blocked());
        assertTrue(host.taps.isEmpty());
    }

    private static final class ScriptedHost implements FortuneHutWish.Host {
        private final Deque<RawImageData> frames = new ArrayDeque<>();
        private final Deque<String> costs = new ArrayDeque<>();
        private final List<AreaData> taps = new ArrayList<>();

        ScriptedHost(RawImageData... frames) {
            this.frames.addAll(List.of(frames));
        }

        @Override
        public RawImageData capture() {
            return frames.removeFirst();
        }

        @Override
        public String read(RawImageData frame, AreaData area, OcrSettingsData settings) {
            if (area.equals(FortuneHutWish.COST) && !costs.isEmpty()) {
                return costs.removeFirst();
            }
            return FortuneHutWish.recognize(frame, area, settings);
        }

        @Override
        public void tap(AreaData area) {
            taps.add(area);
        }

        @Override
        public void waitMillis(long millis) {
        }
    }
}
