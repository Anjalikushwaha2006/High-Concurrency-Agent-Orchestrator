package com.zaalima.orchestrator.monitoring;

/** A point-in-time copy of the task-request counters. Durations are in milliseconds. */
public record ExecutionStats(
        long total,
        long succeeded,
        long clientErrors,
        long serverErrors,
        int inFlight,
        int peakInFlight,
        double averageMillis,
        double maxMillis) {

    public long failed() {
        return clientErrors + serverErrors;
    }
}
