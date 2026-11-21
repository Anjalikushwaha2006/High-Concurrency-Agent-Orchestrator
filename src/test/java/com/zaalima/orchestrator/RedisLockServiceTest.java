package com.zaalima.orchestrator;
 
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
 
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
 
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
 
import com.zaalima.orchestrator.controller.TaskLockController;
import com.zaalima.orchestrator.lock.RedisLockService;
 
/**
 * These tests need a REAL Redis on localhost:6379. Start it with:   docker compose up -d
 * If Redis is not running the tests FAIL with a clear message (they are never silently skipped).
 */
@SpringBootTest(properties = "grpc.server.port=-1")
class RedisLockServiceTest {
 
    @Autowired RedisLockService locks;
    @Autowired TaskLockController controller;
    @Autowired StringRedisTemplate redis;
 
    /** Redis keys created by a test, removed again after the test. */
    private final List<String> createdKeys = new ArrayList<>();
 
    @BeforeEach
    void requireRedis() {
        try {
            redis.hasKey("redis-connection-check");
        } catch (Exception e) {
            fail("Redis is not reachable on localhost:6379. Start it with: docker compose up -d", e);
        }
    }
 
    @AfterEach
    void cleanUp() {
        if (!createdKeys.isEmpty()) {
            redis.delete(createdKeys);
        }
    }
 
    private String res() {
        String r = "test-" + UUID.randomUUID();
        createdKeys.add("lock:" + r);
        return r;
    }
 
    /** A task id for controller tests (the controller locks the resource "task:<id>"). */
    private String taskId() {
        String id = UUID.randomUUID().toString();
        createdKeys.add("lock:task:" + id);
        return id;
    }
 
    private void waitUntilLocked(String taskId) throws InterruptedException {
        for (int i = 0; i < 100 && !Boolean.TRUE.equals(redis.hasKey("lock:task:" + taskId)); i++) {
            Thread.sleep(20);
        }
        assertTrue(Boolean.TRUE.equals(redis.hasKey("lock:task:" + taskId)), "task was never locked");
    }
 
    // ---------- lock service ----------
 
    @Test
    void acquireThenSecondAttemptFails() {
        String r = res();
        Optional<String> first = locks.tryLock(r, Duration.ofSeconds(10));
        assertTrue(first.isPresent());
        assertTrue(locks.tryLock(r, Duration.ofSeconds(10)).isEmpty());
    }
 
    @Test
    void releaseAllowsReacquire() {
        String r = res();
        String token = locks.tryLock(r, Duration.ofSeconds(10)).orElseThrow();
        assertTrue(locks.unlock(r, token));
        assertTrue(locks.tryLock(r, Duration.ofSeconds(10)).isPresent());
    }
 
    @Test
    void wrongTokenCannotRelease() {
        String r = res();
        locks.tryLock(r, Duration.ofSeconds(10)).orElseThrow();
        assertFalse(locks.unlock(r, "not-my-token"));
        assertTrue(locks.tryLock(r, Duration.ofSeconds(10)).isEmpty());   // still held by the real owner
    }
 
    @Test
    void lockExpiresAfterTtl() throws Exception {
        String r = res();
        locks.tryLock(r, Duration.ofMillis(300)).orElseThrow();
        Thread.sleep(600);
        assertTrue(locks.tryLock(r, Duration.ofSeconds(5)).isPresent());
    }
 
    @Test
    void extendWorksOnlyForTheOwner() throws Exception {
        String r = res();
        String token = locks.tryLock(r, Duration.ofMillis(300)).orElseThrow();
        assertTrue(locks.extend(r, token, Duration.ofSeconds(10)));
        Thread.sleep(600);                                                 // would have expired without extend
        assertTrue(locks.tryLock(r, Duration.ofSeconds(5)).isEmpty());
        assertFalse(locks.extend(r, "not-my-token", Duration.ofSeconds(10)));
    }
 
    @Test
    void onlyOneOfManyConcurrentCallersWins() throws Exception {
        String r = res();
        int callers = 20;
        AtomicInteger winners = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
 
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < callers; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    if (locks.tryLock(r, Duration.ofSeconds(10)).isPresent()) {
                        winners.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            // get() re-throws anything that went wrong inside a thread, so errors cannot hide
            for (Future<?> f : futures) {
                f.get(30, TimeUnit.SECONDS);
            }
        }
 
        assertEquals(callers, futures.size());
        assertEquals(1, winners.get());
    }
 
    // ---------- controller ----------
 
    @Test
    void secondsOutsideTheAllowedRangeGives400() {
        String id = taskId();
        for (int bad : new int[] {Integer.MIN_VALUE, -1, 0, 61, 1000, Integer.MAX_VALUE}) {
            assertEquals(400, controller.process(id, bad).getStatusCode().value(), "seconds=" + bad);
        }
        assertFalse(Boolean.TRUE.equals(redis.hasKey("lock:task:" + id)), "a rejected request must not take the lock");
    }
 
    @Test
    void validRequestIsProcessedAndLockIsReleased() {
        String id = taskId();
        ResponseEntity<Map<String, String>> response = controller.process(id, 1);
        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getBody().get("result").startsWith("processed by"));
        assertFalse(Boolean.TRUE.equals(redis.hasKey("lock:task:" + id)));
    }
 
    @Test
    void secondCallerGets409WhileTheFirstIsRunning() throws Exception {
        String id = taskId();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<ResponseEntity<Map<String, String>>> first = executor.submit(() -> controller.process(id, 2));
            waitUntilLocked(id);
            assertEquals(409, controller.process(id, 1).getStatusCode().value());
            assertEquals(200, first.get(15, TimeUnit.SECONDS).getStatusCode().value());
        }
    }
 
    @Test
    void interruptedWorkGives500AndStillReleasesTheLock() throws Exception {
        String id = taskId();
        AtomicReference<ResponseEntity<Map<String, String>>> response = new AtomicReference<>();
        Thread worker = new Thread(() -> response.set(controller.process(id, 30)));
        worker.start();
        waitUntilLocked(id);
        Thread.sleep(200);                 // let the worker settle into its simulated work
        worker.interrupt();
        worker.join(10_000);
 
        assertFalse(worker.isAlive(), "worker did not stop");
        assertNotNull(response.get(), "controller must return a response");
        assertEquals(500, response.get().getStatusCode().value());
        assertFalse(Boolean.TRUE.equals(redis.hasKey("lock:task:" + id)), "lock must be released after an interrupt");
    }
}
