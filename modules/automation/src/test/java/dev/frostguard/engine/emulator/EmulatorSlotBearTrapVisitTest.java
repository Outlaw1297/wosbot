package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

/** An account that comes only for its Bear Trap runs on top of the configured number of emulators. */
class EmulatorSlotBearTrapVisitTest {

    private final EmulatorController controller = EmulatorController.getInstance();
    private final List<ExecutorService> workers = new ArrayList<>();
    private int limit;

    @BeforeEach
    @AfterEach
    void freeAllSlots() {
        workers.forEach(ExecutorService::shutdownNow);
        controller.resetSlots();
        limit = controller.getMaxRunningEmulators();
    }

    @Test
    void theVisitGetsAnEmulatorAlthoughAllSlotsAreTaken() throws Exception {
        for (int i = 0; i < limit; i++) {
            claim(account(i)).get(5, TimeUnit.SECONDS);
        }
        Future<?> waiting = claim(account(50));
        assertThrows(TimeoutException.class, () -> waiting.get(1500, TimeUnit.MILLISECONDS));

        claim(visitor(90)).get(5, TimeUnit.SECONDS);

        assertFalse(waiting.isDone(), "the limit still holds for everyone else");
    }

    @Test
    void theVisitLeavesAllSlotsToTheOthers() throws Exception {
        claim(visitor(90)).get(5, TimeUnit.SECONDS);
        assertEquals(limit + 1, controller.getMaxRunningEmulators(), "so nothing is closed as one too many");

        for (int i = 0; i < limit; i++) {
            claim(account(i)).get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void theEmulatorCountsAgainWhenTheVisitIsOver() {
        AccountDescriptor visitor = visitor(90);
        assertEquals(1, EmulatorController.countedSlots(List.of(visitor, account(1))));

        visitor.setConfig(ConfigurationKeyEnum.BEAR_TRAP_OUTSIDE_HOURS_BOOL, false);

        assertEquals(2, EmulatorController.countedSlots(List.of(visitor, account(1))));
    }

    @Test
    void aWaitingVisitDoesNotMakeOthersCloseTheirEmulator() throws Exception {
        AccountDescriptor holder = visitor(90);
        claim(holder).get(5, TimeUnit.SECONDS);
        Future<?> sibling = claim(visitor(90));
        assertThrows(TimeoutException.class, () -> sibling.get(1500, TimeUnit.MILLISECONDS));

        assertFalse(controller.hasWaitingProfilesOnOtherEmulators("slot-1"));

        for (int i = 0; i < limit; i++) {
            claim(account(i)).get(5, TimeUnit.SECONDS);
        }
        Future<?> normal = claim(account(50));
        assertThrows(TimeoutException.class, () -> normal.get(1500, TimeUnit.MILLISECONDS));
        assertTrue(controller.hasWaitingProfilesOnOtherEmulators("slot-1"));
    }

    /** Every profile has its own worker thread, which is what a slot belongs to. */
    private Future<?> claim(AccountDescriptor account) {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        workers.add(worker);
        return worker.submit(() -> {
            controller.adquireEmulatorSlot(account, (thread, position) -> { });
            return null;
        });
    }

    private static AccountDescriptor account(int device) {
        return new AccountDescriptor(1000L + device, "Account " + device, "slot-" + device, true, 50L, 30L);
    }

    private static AccountDescriptor visitor(int device) {
        AccountDescriptor account = account(device);
        LocalDateTime now = LocalDateTime.now();
        String closed = DateTimeFormatter.ofPattern("HH:mm").format(now.plusHours(6)) + "-"
                + DateTimeFormatter.ofPattern("HH:mm").format(now.plusHours(7));
        account.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING, closed);
        account.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKEND_STRING, closed);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_OUTSIDE_HOURS_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING,
                DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm").format(LocalDateTime.now(ZoneOffset.UTC)));
        return account;
    }
}
