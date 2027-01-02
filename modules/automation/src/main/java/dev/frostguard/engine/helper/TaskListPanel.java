package dev.frostguard.engine.helper;

import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;

/**
 * The city Task List covers Home controls, including Pets. The Home furnace
 * can still match while the list is open.
 */
public final class TaskListPanel {

    private static final Logger log = LoggerFactory.getLogger(TaskListPanel.class);

    static final int MAX_CLOSE_ATTEMPTS = 2;
    private static final long CLOSE_SETTLE_MS = 600L;

    private TaskListPanel() {
    }

    public static boolean isOpen(EmulatorController emu, String device) {
        return isOpen(readTitle(emu, device));
    }

    static boolean isOpen(String title) {
        String normalized = title == null ? "" : title.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("tasklist") || (normalized.contains("task") && normalized.contains("list"));
    }

    /** Closes the list when it is open and returns whether a close was attempted. */
    public static boolean closeIfOpen(EmulatorController emu, String device) {
        if (!isOpen(emu, device)) {
            return false;
        }
        close(device,
                () -> isOpen(emu, device),
                () -> emu.tapInteractions(device).tapInside(CommonGameAreas.TASK_LIST_CLOSE),
                TaskListPanel::sleep);
        return true;
    }

    static boolean close(String device, BooleanSupplier stillOpen, Runnable tapClose, LongConsumer sleeper) {
        for (int attempt = 1; attempt <= MAX_CLOSE_ATTEMPTS; attempt++) {
            log.info("Task List covers the city on {} (attempt {}/{}); closing it.",
                    device, attempt, MAX_CLOSE_ATTEMPTS);
            tapClose.run();
            sleeper.accept(CLOSE_SETTLE_MS);
            if (!stillOpen.getAsBoolean()) {
                log.info("Task List on {} closed.", device);
                return true;
            }
        }
        log.warn("Task List on {} is still open after {} close attempts.", device, MAX_CLOSE_ATTEMPTS);
        return false;
    }

    private static String readTitle(EmulatorController emu, String device) {
        try {
            String text = emu.readText(device, CommonGameAreas.TASK_LIST_TITLE.topLeft(),
                    CommonGameAreas.TASK_LIST_TITLE.bottomRight(),
                    CommonOCRSettings.WHITE_PANEL_TITLE_SETTINGS);
            return text == null ? "" : text;
        } catch (Exception unreadable) {
            return "";
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CancellationException("TaskListPanel interrupted");
        }
    }
}
