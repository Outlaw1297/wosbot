package dev.frostguard.engine.helper;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;

/**
 * Best-effort leave for an open Fishing cast. Android Back only toggles Pause,
 * so recovery must tap Pause then Exit before home/world can be reached.
 */
public final class FishingMinigameExit {

    static final AreaData PAUSE = AreaData.of(645, 0, 720, 85);
    static final AreaData EXIT = AreaData.of(185, 570, 330, 710);

    public interface Host {
        ImageSearchResultData locate(TemplatesEnum template, AreaData area);

        void tap(ImageSearchResultData hit);

        void waitMillis(long millis);
    }

    private FishingMinigameExit() {
    }

    /**
     * @return {@code true} when Pause→Exit or an already-open Exit was tapped
     */
    public static boolean tryExit(Host host) {
        if (host == null) {
            return false;
        }
        ImageSearchResultData pause = host.locate(TemplatesEnum.FISHING_PAUSE, PAUSE);
        if (pause != null && pause.isFound()) {
            host.tap(pause);
            host.waitMillis(700);
        }

        ImageSearchResultData exit = host.locate(TemplatesEnum.FISHING_PAUSE_EXIT, EXIT);
        if (exit == null || !exit.isFound()) {
            return false;
        }
        host.tap(exit);
        host.waitMillis(900);
        return true;
    }
}
