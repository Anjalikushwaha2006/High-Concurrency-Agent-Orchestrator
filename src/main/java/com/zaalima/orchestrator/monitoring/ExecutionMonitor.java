package com.zaalima.orchestrator.monitoring;

import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Counts the task requests the orchestrator receives: how many, how many succeeded or failed,
 * how long they took and how many ran at the same time. Lock-free (LongAdder / atomics), so it is safe and
 * cheap to call from thousands of virtual threads at once and it never pins a carrier thread.
 */
@Component
public class ExecutionMonitor {

    private final LongAdder total = new LongAdder();
    private final LongAdder succeeded = new LongAdder();
    private final LongAdder clientErrors = new LongAdder();
    private final LongAdder serverErrors = new LongAdder();
    private final LongAdder totalNanos = new LongAdder();
    private final AtomicLong maxNanos = new AtomicLong();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicInteger peakInFlight = new AtomicInteger();

    /** Call when a request begins. */
    public void requestStarted() {
        int now = inFlight.incrementAndGet();
        peakInFlight.accumulateAndGet(now, Math::max);
    }

    /** Call when a request ends, with the HTTP status that was returned. */
    public void requestFinished(int httpStatus, long durationNanos) {
        inFlight.updateAndGet(current -> Math.max(0, current - 1));
        total.increment();
        totalNanos.add(durationNanos);
        maxNanos.accumulateAndGet(durationNanos, Math::max);
        if (httpStatus >= 200 && httpStatus < 400) {
            succeeded.increment();
        } else if (httpStatus >= 400 && httpStatus < 500) {
            clientErrors.increment();
        } else {
            serverErrors.increment();
        }
    }

    public ExecutionStats snapshot() {
        long count = total.sum();
        double averageMillis = count == 0 ? 0.0 : totalNanos.sum() / 1_000_000.0 / count;
        return new ExecutionStats(
                count,
                succeeded.sum(),
                clientErrors.sum(),
                serverErrors.sum(),
                inFlight.get(),
                peakInFlight.get(),
                averageMillis,
                maxNanos.get() / 1_000_000.0);
    }

    /** Sets every counter back to zero (used by tests). */
    public void reset() {
        total.reset();
        succeeded.reset();
        clientErrors.reset();
        serverErrors.reset();
        totalNanos.reset();
        maxNanos.set(0);
        inFlight.set(0);
        peakInFlight.set(0);
    }
}
