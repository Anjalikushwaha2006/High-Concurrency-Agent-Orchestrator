package com.zaalima.orchestrator.grpc.client;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Tests the check DemoAgent does after it asks the heartbeat thread to stop. */
class ThreadStopperTest {

    @Test
    void reportsTrueWhenTheThreadStopsInTime() throws Exception {
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                // stops, like the real heartbeat loop
            }
        });
        t.start();
        assertTrue(ThreadStopper.interruptAndWait(t, Duration.ofSeconds(3)));
        assertFalse(t.isAlive());
    }

    @Test
    void reportsFalseWhenTheThreadIgnoresTheInterrupt() throws Exception {
        Flag.stop = false;
        Thread t = new Thread(() -> {
            while (!Flag.stop) {
                try {
                    Thread.sleep(20);
                } catch (InterruptedException ignored) {
                    // a stuck thread: swallows the interrupt and keeps running
                }
            }
        });
        t.setDaemon(true);
        t.start();
        try {
            long start = System.nanoTime();
            assertFalse(ThreadStopper.interruptAndWait(t, Duration.ofMillis(200)), "must report the timeout");
            assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() < 2000, "must not wait much longer than the timeout");
            assertTrue(t.isAlive());
        } finally {
            Flag.stop = true;
            t.join(2000);
        }
    }

    private static final class Flag {
        static volatile boolean stop;
    }
}
