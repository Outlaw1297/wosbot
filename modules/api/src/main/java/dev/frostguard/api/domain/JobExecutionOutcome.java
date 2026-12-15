package dev.frostguard.api.domain;

/**
 * Queue-boundary outcome for one recorded job execution.
 * Preempted runs stay neutral so they do not inflate success or failure totals.
 */
public enum JobExecutionOutcome {
    SUCCESS,
    FAILURE,
    NEUTRAL
}
