package com.kitaha.platform.iam.auth.session;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Clock;
import com.kitaha.framework.security.configuration.ManagedDeviceAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * One atomic compare-and-set per Sa subject. The command may be re-evaluated on
 * contention and must NOT issue credentials, call Sa-Token or perform other I/O.
 */
final class RedisDeviceSessionStore {
    private static final DefaultRedisScript<Long> SWAP = new DefaultRedisScript<>("""
            local actual = redis.call('HGET', KEYS[1], 'snapshot')
            if (actual or '') ~= ARGV[1] then return 0 end
            redis.call('DEL', KEYS[1])
            if ARGV[2] ~= '' then
              redis.call('HSET', KEYS[1], 'snapshot', ARGV[2])
              for i = 4, #ARGV, 2 do
                redis.call('HSET', KEYS[1], ARGV[i], ARGV[i+1])
              end
              redis.call('EXPIRE', KEYS[1], ARGV[3])
            end
            return 1
            """, Long.class);

    private static final ObjectMapper JSON = new ObjectMapper();
    private final StringRedisTemplate redis;
    private final DeviceSessions.Policy policy;
    private final Clock clock;
    private final String scope;

    RedisDeviceSessionStore(StringRedisTemplate redis, DeviceSessions.Policy policy, Clock clock, String scope) {
        if (scope == null || !scope.matches("[A-Za-z0-9_-]{1,96}")) throw new IllegalArgumentException();
        this.scope = scope;
        this.redis = Objects.requireNonNull(redis);
        this.policy = Objects.requireNonNull(policy);
        this.clock = Objects.requireNonNull(clock);
    }

    <T> T update(long subject, Function<DeviceSessions, T> command) {
        String key = ManagedDeviceAccess.accountKey(scope, subject);
        for (int attempt = 0; attempt < 12; attempt++) {
            String raw = redis.<String, String>opsForHash().get(key, "snapshot");
            DeviceSessions.Snapshot before = decode(raw, subject);
            long now = clock.instant().getEpochSecond();
            var state = new DeviceSessions(before, policy, now);
            T result = command.apply(state);
            var after = state.snapshot();
            if (after.equals(before)) return result;
            long ttl = Math.min(after.expiresAt() - now, Long.MAX_VALUE / 2000);
            String value = ttl > 0 ? encode(after) : "";
            if (clock.instant().getEpochSecond() != now) continue;
            var args = new ArrayList<>(List.of(raw == null ? "" : raw, value, Long.toString(ttl)));
            for (var login : after.active().values()) {
                if (login.accessUntil() <= now) continue;
                args.add(ManagedDeviceAccess.field(login.installation().owner().tenantId(), login.digests().access()));
                args.add(ManagedDeviceAccess.Terminal.DESKTOP.projection(login.accessUntil()));
            }
            for (var web : after.browsers().values()) {
                args.add(ManagedDeviceAccess.field(web.owner().tenantId(), web.access()));
                args.add(ManagedDeviceAccess.Terminal.WEB.projection(web.expires()));
            }
            Long updated = redis.execute(SWAP, List.of(key), args.toArray());
            if (Long.valueOf(1).equals(updated)) return result;
            if (!Long.valueOf(0).equals(updated)) throw new IllegalStateException("Session outcome unknown");
        }
        throw new IllegalStateException("Session contention");
    }

    private static DeviceSessions.Snapshot decode(String raw, long subject) {
        if (raw == null) return DeviceSessions.Snapshot.empty(subject);
        try {
            var snapshot = JSON.readValue(raw, DeviceSessions.Snapshot.class);
            if (snapshot != null && snapshot.subject() == subject) return snapshot;
        } catch (JsonProcessingException ignored) {
            // Never include Redis values or the parser's input in the outward exception.
        }
        throw new IllegalStateException("Invalid session snapshot");
    }

    private static String encode(DeviceSessions.Snapshot snapshot) {
        try {
            return JSON.writeValueAsString(snapshot);
        } catch (JsonProcessingException ignored) {
            throw new IllegalStateException("Cannot encode session snapshot");
        }
    }
}
