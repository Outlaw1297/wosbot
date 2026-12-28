package dev.frostguard.engine.helper;

import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.nav.CommonGameAreas;

/**
 * The city Overview panel (Schedule / Resource Production). It leaves the top
 * bar visible, so the Home anchor still matches while the panel covers the
 * city and the sidebar trigger.
 */
public final class OverviewPanel {

    private static final Logger log = LoggerFactory.getLogger(OverviewPanel.class);

    static final int THRESHOLD = 90;
    static final int MAX_CLOSE_ATTEMPTS = 2;
    private static final long CLOSE_SETTLE_MS = 600L;

    private OverviewPanel() {
    }

    public static boolean isOpen(EmulatorController emu, String device, RawImageData frame) {
        if (frame == null) {
            return false;
        }
        AreaData area = CommonGameAreas.OVERVIEW_PANEL_TITLE;
        ImageSearchResultData title = emu.locatePattern(device, frame, TemplatesEnum.GAME_HOME_OVERVIEW_TITLE,
                area.topLeft(), area.bottomRight(), THRESHOLD);
        return title != null && title.isFound();
    }

    /** Closes the panel when it is open and returns whether a close was attempted. */
    public static boolean closeIfOpen(EmulatorController emu, String device) {
        return closeIfOpen(emu, device, emu.captureScreen(device));
    }

    /** Same as {@link #closeIfOpen(EmulatorController, String)}, starting from an existing frame. */
    public static boolean closeIfOpen(EmulatorController emu, String device, RawImageData frame) {
        if (!isOpen(emu, device, frame)) {
            return false;
        }
        close(device,
                () -> isOpen(emu, device, emu.captureScreen(device)),
                () -> emu.tapInteractions(device).tapInside(CommonGameAreas.OVERVIEW_PANEL_CLOSE),
                OverviewPanel::sleep);
        return true;
    }

    /** Taps close on a panel already seen and returns whether a fresh frame shows it gone. */
    static boolean close(String device, BooleanSupplier stillOpen, Runnable tapClose, LongConsumer sleeper) {
        for (int attempt = 1; attempt <= MAX_CLOSE_ATTEMPTS; attempt++) {
            log.info("Overview panel covers the city on {} (attempt {}/{}); closing it.",
                    device, attempt, MAX_CLOSE_ATTEMPTS);
            tapClose.run();
            sleeper.accept(CLOSE_SETTLE_MS);
            if (!stillOpen.getAsBoolean()) {
                log.info("Overview panel on {} closed.", device);
                return true;
            }
        }
        log.warn("Overview panel on {} is still open after {} close attempts.", device, MAX_CLOSE_ATTEMPTS);
        return false;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CancellationException("OverviewPanel interrupted");
        }
    }
}
