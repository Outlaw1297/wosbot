package dev.frostguard.engine.schedule;

/**
 * Counts the warnings and errors one task run logs, so run history can flag a
 * run that returned normally but reported a problem, such as an unknown outcome.
 */
final class TaskRunWarnings {

    private int count;
    private String first;

    synchronized void reset() {
        count = 0;
        first = null;
    }

    synchronized void record(String message) {
        count++;
        if (first == null && message != null && !message.isBlank()) {
            first = message.strip();
        }
    }

    synchronized int count() {
        return count;
    }

    synchronized String first() {
        return first;
    }
}
