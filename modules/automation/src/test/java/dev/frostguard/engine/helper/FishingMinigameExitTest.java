package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;

class FishingMinigameExitTest {

    @Test
    void tapsPauseThenExitWhenBothVisible() {
        ScriptedHost host = new ScriptedHost()
                .pause(true)
                .exit(true);

        assertTrue(FishingMinigameExit.tryExit(host));
        assertEquals(List.of(TemplatesEnum.FISHING_PAUSE, TemplatesEnum.FISHING_PAUSE_EXIT),
                host.tapped);
    }

    @Test
    void tapsExitAloneWhenAlreadyPaused() {
        ScriptedHost host = new ScriptedHost()
                .pause(false)
                .exit(true);

        assertTrue(FishingMinigameExit.tryExit(host));
        assertEquals(List.of(TemplatesEnum.FISHING_PAUSE_EXIT), host.tapped);
    }

    @Test
    void returnsFalseWhenNeitherControlIsPresent() {
        ScriptedHost host = new ScriptedHost()
                .pause(false)
                .exit(false);

        assertFalse(FishingMinigameExit.tryExit(host));
        assertTrue(host.tapped.isEmpty());
    }

    private static final class ScriptedHost implements FishingMinigameExit.Host {
        private boolean pauseVisible;
        private boolean exitVisible;
        private TemplatesEnum lastLocated;
        private final List<TemplatesEnum> tapped = new ArrayList<>();

        ScriptedHost pause(boolean visible) {
            pauseVisible = visible;
            return this;
        }

        ScriptedHost exit(boolean visible) {
            exitVisible = visible;
            return this;
        }

        @Override
        public ImageSearchResultData locate(TemplatesEnum template, AreaData area) {
            lastLocated = template;
            if (template == TemplatesEnum.FISHING_PAUSE) {
                return pauseVisible ? ImageSearchResultData.hit(680, 40, 100) : miss();
            }
            if (template == TemplatesEnum.FISHING_PAUSE_EXIT) {
                return exitVisible ? ImageSearchResultData.hit(250, 640, 100) : miss();
            }
            return miss();
        }

        @Override
        public void tap(ImageSearchResultData hit) {
            tapped.add(lastLocated);
        }

        @Override
        public void waitMillis(long millis) {
        }

        private static ImageSearchResultData miss() {
            return new ImageSearchResultData(false, null, 0);
        }
    }
}
