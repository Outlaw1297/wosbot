package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.schedule.SlotUrgency;

/** Drives the real slot queue of the controller with one thread per profile. */
class EmulatorUrgentSlotTest {

    private final EmulatorController controller = EmulatorController.getInstance();
    private final BlockingQueue<String> served = new LinkedBlockingQueue<>();
    private final List<Worker> workers = new ArrayList<>();
    private final List<Worker> holders = new ArrayList<>();

    @BeforeEach
    void fillEverySlot() throws InterruptedException {
        controller.resetSlots();
        for (int i = 0; i < controller.getMaxRunningEmulators(); i++) {
            Worker holder = start("holder" + i, 0);
            assertEquals(holder.name, nextServed());
            holders.add(holder);
        }
    }

    @AfterEach
    void stopWorkers() throws InterruptedException {
        for (Worker worker : workers) {
            worker.thread.interrupt();
            worker.thread.join(5_000);
        }
        controller.resetSlots();
    }

    @Test
    void freeSlotGoesToTheProfileThatBecameUrgentWhileWaiting() throws InterruptedException {
        Worker ordinary = startWaiting("ordinary", 100);
        Worker trap = startWaiting("trap", 1);

        trap.urgency = SlotUrgency.BEAR_TRAP;
        assertEquals(1, trap.awaitRank(1));
        holders.get(0).release.release();

        assertEquals("trap", nextServed());
        assertEquals(1, trap.grants);
        holders.get(1).release.release();
        assertEquals(ordinary.name, nextServed());
    }

    @Test
    void urgentWaiterIsServedBeforeOthersWhenTheHeadIsBlocked() throws InterruptedException {
        Worker blocked = startWaiting("blocked", 100, holders.get(0).device);
        Worker ordinary = startWaiting("ordinary", 50);
        Worker shield = startWaiting("shield", 1);
        blocked.urgency = SlotUrgency.BEAR_TRAP;
        shield.urgency = SlotUrgency.CITY_SHIELD;
        assertEquals(2, shield.awaitRank(2));

        holders.get(1).release.release();

        assertEquals("shield", nextServed());
        assertEquals(0, ordinary.grants);
    }

    @Test
    void interruptedWaiterDoesNotBlockTheQueue() throws InterruptedException {
        Worker gone = startWaiting("gone", 100);
        gone.urgency = SlotUrgency.BEAR_TRAP;
        assertEquals(1, gone.awaitRank(1));
        startWaiting("next", 1);

        gone.thread.interrupt();
        gone.thread.join(5_000);
        holders.get(0).release.release();

        assertEquals("next", nextServed());
    }

    private String nextServed() throws InterruptedException {
        return served.poll(10, TimeUnit.SECONDS);
    }

    private Worker start(String name, long priority) {
        return start(name, priority, name);
    }

    private Worker start(String name, long priority, String device) {
        Worker worker = new Worker(workers.size() + 1L, name, device, priority);
        workers.add(worker);
        worker.thread.start();
        return worker;
    }

    private Worker startWaiting(String name, long priority) throws InterruptedException {
        return startWaiting(name, priority, name);
    }

    private Worker startWaiting(String name, long priority, String device) throws InterruptedException {
        Worker worker = start(name, priority, device);
        assertTrue(worker.queued.await(10, TimeUnit.SECONDS));
        return worker;
    }

    private final class Worker implements SlotUrgency.Source {
        private final String name;
        private final String device;
        private final Thread thread;
        private final Semaphore release = new Semaphore(0);
        private final CountDownLatch queued = new CountDownLatch(1);
        private final BlockingQueue<Integer> ranks = new LinkedBlockingQueue<>();
        private volatile SlotUrgency urgency = SlotUrgency.NONE;
        private volatile int grants;

        private Worker(long id, String name, String device, long priority) {
            this.name = name;
            this.device = device;
            AccountDescriptor profile = new AccountDescriptor(id, name, device, true, priority, 0L);
            thread = new Thread(() -> {
                try {
                    controller.adquireEmulatorSlot(profile, (t, rank) -> {
                        ranks.add(rank);
                        queued.countDown();
                    }, this);
                    served.add(name);
                    release.acquire();
                    controller.releaseEmulatorSlot(profile, false);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            thread.setDaemon(true);
        }

        private int awaitRank(int expected) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            Integer rank = null;
            while (System.nanoTime() < deadline) {
                rank = ranks.poll(1, TimeUnit.SECONDS);
                if (rank != null && rank == expected) {
                    return rank;
                }
            }
            return rank == null ? -1 : rank;
        }

        @Override
        public SlotUrgency current() {
            return urgency;
        }

        @Override
        public void granted(SlotUrgency granted) {
            grants++;
        }
    }
}
