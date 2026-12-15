package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.config.VirtualThreadConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.locks.ReentrantLock;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;
import org.junit.jupiter.api.Test;

class VirtualThreadPinningTest {

    private interface Work {
        void run() throws Exception;
    }

    private long countPinnedEvents(Work work) throws Exception {
        Path file = Files.createTempFile("pinning", ".jfr");
        try (Recording recording = new Recording()) {
            recording.enable("jdk.VirtualThreadPinned").withThreshold(Duration.ofMillis(10));
            recording.start();
            work.run();
            recording.stop();
            recording.dump(file);
        }
        long count = 0;
        for (RecordedEvent e : RecordingFile.readAllEvents(file)) {
            if (e.getEventType().getName().equals("jdk.VirtualThreadPinned")) {
                count++;
            }
        }
        Files.deleteIfExists(file);
        return count;
    }

    private void runTasks(boolean useSynchronized) throws Exception {
        ExecutorService executor = new VirtualThreadConfig().agentExecutor();
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            futures.add(executor.submit(() -> {
                if (useSynchronized) {
                    Object monitor = new Object();
                    synchronized (monitor) {
                        Thread.sleep(50);
                    }
                } else {
                    ReentrantLock lock = new ReentrantLock();
                    lock.lock();
                    try {
                        Thread.sleep(50);
                    } finally {
                        lock.unlock();
                    }
                }
                return null;
            }));
        }
        for (Future<?> f : futures) {
            f.get();
        }
        executor.close();
    }

    @Test
    void synchronizedBlockingCausesPinning() throws Exception {
        long pinned = countPinnedEvents(() -> runTasks(true));
        System.out.println("PINNING REPORT: synchronized + sleep -> pinned events = " + pinned);
        assertTrue(pinned > 0, "synchronized + blocking should pin virtual threads");
    }

    @Test
    void reentrantLockDoesNotCausePinning() throws Exception {
        long pinned = countPinnedEvents(() -> runTasks(false));
        System.out.println("PINNING REPORT: ReentrantLock + sleep -> pinned events = " + pinned);
        assertEquals(0, pinned, "ReentrantLock should not pin virtual threads");
    }
}