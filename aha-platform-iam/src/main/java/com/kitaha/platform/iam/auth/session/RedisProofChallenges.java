package com.kitaha.platform.iam.auth.session;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

final class RedisProofChallenges implements InstallationProof.Challenges {
    private static final DefaultRedisScript<Long> CONSUME = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= 'issued' then return 0 end
            if not redis.call('SET', KEYS[2], 'used', 'NX', 'EX', 121) then return 0 end
            redis.call('DEL', KEYS[1])
            return 1
            """, Long.class);
    private final StringRedisTemplate redis;
    private final String prefix;

    RedisProofChallenges(StringRedisTemplate redis, String scope) {
        if (scope == null || !scope.matches("[A-Za-z0-9_-]{1,96}")) throw new IllegalArgumentException();
        this.redis = Objects.requireNonNull(redis);
        // Both keys must map to the same Redis cluster slot.
        prefix = "aha:iam:device:proof:{" + scope + "}:";
    }

    @Override
    public String issue() {
        String nonce = InstallationProof.randomId();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(nonceKey(nonce), "issued", Duration.ofSeconds(120))))
            throw new IllegalStateException("Cannot issue challenge");
        return nonce;
    }

    @Override
    public boolean consume(String nonce, String thumbprint, String jti) {
        String replay = prefix + "jti:" + InstallationProof.digest(thumbprint + "." + jti);
        Long result = redis.execute(CONSUME, List.of(nonceKey(nonce), replay));
        if (result == null) throw new IllegalStateException("Challenge outcome unknown");
        return result == 1L;
    }

    private String nonceKey(String nonce) {
        return prefix + "nonce:" + InstallationProof.digest(nonce);
    }
}
