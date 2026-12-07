package com.zaalima.orchestrator.monitoring;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExecutionMonitorTest {

    private ExecutionMonitor monitor;

    @BeforeEach
    void setUp() {
        monitor = new ExecutionMonitor();
    }

    @Test
    void startsAtZero() {
        ExecutionStats s = monitor.snapshot();

        assertEquals(0, s.total());
        assertEquals(0, s.succeeded());
        assertEquals(0, s.failed());
        assertEquals(0, s.inFlight());
        assertEquals(0.0, s.averageMillis(), 0.0001);
        assertEquals(0.0, s.maxMillis(), 0.0001);
    }

    @Test
    void classifiesRequestsByStatus() {
        for (int status : new int[]{200, 201, 302, 400, 404, 500, 503}) {
            monitor.requestStarted();
            monitor.requestFinished(status, 1_000_000);
        }

        ExecutionStats s = monitor.snapshot();
        assertEquals(7, s.total());
        assertEquals(3, s.succeeded());
        assertEquals(2, s.clientErrors());
        assertEquals(2, s.serverErrors());
        assertEquals(4, s.failed());
    }

    @Test
    void tracksInFlightAndItsPeak() {
        monitor.requestStarted();
        monitor.requestStarted();
        monitor.requestStarted();
        assertEquals(3, monitor.snapshot().inFlight());

        monitor.requestFinished(200, 1_000);
        monitor.requestFinished(200, 1_000);

        ExecutionStats s = monitor.snapshot();
        assertEquals(1, s.inFlight());
        assertEquals(3, s.peakInFlight());
    }

    @Test
    void inFlightNeverGoesNegative() {
        monitor.requestFinished(200, 1_000);

        assertEquals(0, monitor.snapshot().inFlight());
    }

    @Test
    void computesAverageAndMaximumDuration() {
        monitor.requestStarted();
        monitor.requestFinished(200, 10_000_000);   // 10 ms
        monitor.requestStarted();
        monitor.requestFinished(200, 30_000_000);   // 30 ms

        ExecutionStats s = monitor.snapshot();
        assertEquals(20.0, s.averageMillis(), 0.0001);
        assertEquals(30.0, s.maxMillis(), 0.0001);
    }

    @Test
    void resetClearsEverything() {
        monitor.requestStarted();
        monitor.requestFinished(500, 5_000_000);

        monitor.reset();

        ExecutionStats s = monitor.snapshot();
        assertEquals(0, s.total());
        assertEquals(0, s.serverErrors());
        assertEquals(0, s.peakInFlight());
        assertEquals(0.0, s.maxMillis(), 0.0001);
    }

    @Test
    void countsAreExactWhenThousandsOfVirtualThreadsReportAtOnce() throws Exception {
        int requests = 5_000;
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                int n = i;
                futures.add(pool.submit(() -> {
                    monitor.requestStarted();
                    monitor.requestFinished(n % 10 == 0 ? 503 : 200, 1_000_000);
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        }

        ExecutionStats s = monitor.snapshot();
        assertEquals(requests, s.total());
        assertEquals(requests - requests / 10, s.succeeded());
        assertEquals(requests / 10, s.serverErrors());
        assertEquals(0, s.inFlight());
        assertTrue(s.peakInFlight() >= 1);
    }
}
