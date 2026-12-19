package dev.frostguard.api.domain;

/** How the task queue saw one task run end. */
public enum TaskRunOutcome {
    /** {@code execute()} returned normally; warnings logged during the run are counted separately. */
    COMPLETED,
    /** A higher-priority rule interrupted the run and the task was requeued. */
    PREEMPTED,
    /** The task requested a profile cooldown; the queue paused until the retry time. */
    COOLDOWN,
    /** The run ended with an exception. */
    FAILED
}
