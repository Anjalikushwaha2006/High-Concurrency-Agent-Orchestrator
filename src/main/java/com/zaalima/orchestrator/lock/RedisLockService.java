package com.zaalima.orchestrator.lock;
 
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
 
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
 
/** Redis-based distributed lock: SET NX PX to acquire, Lua script to release safely. */
@Service
public class RedisLockService {
 
    private static final String PREFIX = "lock:";
 
    // Delete the key only if it still holds OUR token.
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);
 
    // Extend the TTL only if we still own the lock.
    private static final DefaultRedisScript<Long> EXTEND = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('pexpire', KEYS[1], ARGV[2]) else return 0 end",
            Long.class);
 
    private final StringRedisTemplate redis;
 
    public RedisLockService(StringRedisTemplate redis) {
        this.redis = redis;
    }
 
    /** Try to take the lock. Returns the owner token if acquired, empty if someone else holds it. */
    public Optional<String> tryLock(String resource, Duration ttl) {
        String token = UUID.randomUUID().toString();
        Boolean ok = redis.opsForValue().setIfAbsent(PREFIX + resource, token, ttl);
        return Boolean.TRUE.equals(ok) ? Optional.of(token) : Optional.empty();
    }
 
    /** Release the lock. Returns false if the token is wrong or the lock already expired. */
    public boolean unlock(String resource, String token) {
        Long result = redis.execute(RELEASE, List.of(PREFIX + resource), token);
        return result != null && result == 1L;
    }
 
    /** Push the expiry forward for long-running work. */
    public boolean extend(String resource, String token, Duration ttl) {
        Long result = redis.execute(EXTEND, List.of(PREFIX + resource), token,
                String.valueOf(ttl.toMillis()));
        return result != null && result == 1L;
    }
 
    /**
     * Run the work only if we get the lock. Empty means another node is already processing it.
     * The lock is always released, even if the work throws or the thread was interrupted.
     */
    public <T> Optional<T> executeWithLock(String resource, Duration ttl, Supplier<T> work) {
        Optional<String> token = tryLock(resource, ttl);
        if (token.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(work.get());
        } finally {
            releaseEvenIfInterrupted(resource, token.get());
        }
    }
 
    /**
     * A thread whose interrupt flag is set makes Redis calls fail immediately, so the unlock would
     * be skipped and the lock would stay until its TTL runs out. Clear the flag for the unlock call,
     * then put it back so callers still see that the thread was interrupted.
     */
    private void releaseEvenIfInterrupted(String resource, String token) {
        boolean wasInterrupted = Thread.interrupted();
        try {
            unlock(resource, token);
        } finally {
            if (wasInterrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
