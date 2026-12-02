package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AccountDescriptor;

class QueuedEmulatorTaskOrderTest {

    @Test
    void finishedTurnWaitsBehindProfilesThatHaveNotRun() {
        AccountDescriptor waiting = new AccountDescriptor(1L, "waiting", "0", true, 10L, 0L);
        AccountDescriptor finished = new AccountDescriptor(2L, "finished", "1", true, 100L, 0L);
        QueuedEmulatorTask firstWave = new QueuedEmulatorTask(Thread.currentThread(), waiting, 0);
        QueuedEmulatorTask laterTurn = new QueuedEmulatorTask(Thread.currentThread(), finished, 5);

        assertTrue(firstWave.compareTo(laterTurn) < 0);
    }

    @Test
    void equalTurnsKeepHigherPriorityFirst() {
        AccountDescriptor low = new AccountDescriptor(1L, "low", "0", true, 10L, 0L);
        AccountDescriptor high = new AccountDescriptor(2L, "high", "1", true, 100L, 0L);
        QueuedEmulatorTask lowTask = new QueuedEmulatorTask(Thread.currentThread(), low, 0);
        QueuedEmulatorTask highTask = new QueuedEmulatorTask(Thread.currentThread(), high, 0);

        assertTrue(highTask.compareTo(lowTask) < 0);
    }
}
