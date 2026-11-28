package com.zaalima.orchestrator.grpc.client;

import java.time.Duration;

/** Small helper: ask a thread to stop and find out whether it really did. */
final class ThreadStopper {

    private ThreadStopper() {
    }

    /**
     * Interrupts the thread and waits up to {@code timeout} for it to end.
     *
     * @return true if the thread has ended, false if it is still running after the timeout
     */
    static boolean interruptAndWait(Thread thread, Duration timeout) {
        thread.interrupt();
        try {
            thread.join(timeout);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return !thread.isAlive();
    }
}
