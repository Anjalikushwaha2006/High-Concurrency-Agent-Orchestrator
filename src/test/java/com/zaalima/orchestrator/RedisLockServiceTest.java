$code = @'
package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.zaalima.orchestrator.lock.RedisLockService;

@SpringBootTest
class RedisLockServiceTest {

    @Autowired RedisLockService locks;
    @Autowired StringRedisTemplate redis;

    @BeforeEach
    void requireRedis() {
        boolean up;
        try {
            up = "PONG".equals(redis.getConnectionFactory().getConnection().ping());
        } catch (Exception e) {
            up = false;
        }
        Assumptions.assumeTrue(up, "Redis is not running on localhost:6379, skipping");
    }

    private String res() {
        return "test-" + UUID.randomUUID();
    }

    @Test
    void acquireThenSecondAttemptFails() {
        String r = res();
        Optional<String> first = locks.tryLock(r, Duration.ofSeconds(10));
        assertTrue(first.isPresent());
        assertTrue(locks.tryLock(r, Duration.ofSeconds(10)).isEmpty());
        locks.unlock(r, first.get());
    }

    @Test
    void releaseAllowsReacquire() {
        String r = res();
        String token = locks.tryLock(r, Duration.ofSeconds(10)).orElseThrow();
        assertTrue(locks.unlock(r, token));
        assertTrue(locks.tryLock(r, Duration.ofSeconds(10)).isPresent());
        redis.delete("lock:" + r);
    }

    @Test
    void wrongTokenCannotRelease() {
        String r = res();
        String token = locks.tryLock(r, Duration.ofSeconds(10)).orElseThrow();
        assertFalse(locks.unlock(r, "not-my-token"));
        assertTrue(locks.tryLock(r, Duration.ofSeconds(10)).isEmpty());
        locks.unlock(r, token);
    }

    @Test
    void lockExpiresAfterTtl() throws Exception {
        String r = res();
        locks.tryLock(r, Duration.ofMillis(300)).orElseThrow();
        Thread.sleep(600);
        assertTrue(locks.tryLock(r, Duration.ofSeconds(5)).isPresent());
        redis.delete("lock:" + r);
    }

    @Test
    void onlyOneOfManyConcurrentCallersWins() throws Exception {
        String r = res();
        int callers = 20;
        AtomicInteger winners = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < callers; i++) {
                executor.submit(() -> {
                    start.await();
                    if (locks.tryLock(r, Duration.ofSeconds(10)).isPresent()) {
                        winners.incrementAndGet();
                    }
                    return null;
                });
            }
            start.countDown();
        }

        assertEquals(1, winners.get());
        redis.delete("lock:" + r);
    }
}
'@
$path = Join-Path $PWD "src\test\java\com\zaalima\orchestrator\RedisLockServiceTest.java"
[System.IO.File]::WriteAllText($path, $code, (New-Object System.Text.UTF8Encoding($false)))
Get-Item $path | Select Name, Length