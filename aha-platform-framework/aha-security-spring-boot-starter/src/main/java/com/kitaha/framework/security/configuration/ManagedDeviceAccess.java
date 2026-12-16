package com.kitaha.framework.security.configuration;

import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoForRedisTemplate;
import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.stp.StpUtil;
import com.kitaha.framework.security.domain.UserInfoDetails;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;

/** Read-only projection of IAM's committed access generation. All user credentials require committed state. */
public final class ManagedDeviceAccess {
    public static final String ACCESS_TOKEN_PREFIX = "aha_at_";
    private static final java.util.regex.Pattern ACCESS_TOKEN =
            java.util.regex.Pattern.compile(ACCESS_TOKEN_PREFIX + "[a-zA-Z0-9_-]{43}");

    public enum Terminal {
        WEB, DESKTOP;

        public String projection(long expiresAt) {
            return name() + ":" + expiresAt;
        }
    }

    public static boolean isAccessToken(String value) {
        return value != null && ACCESS_TOKEN.matcher(value).matches();
    }

    private ManagedDeviceAccess() {}

    public static String scope(String namespace, String loginType) {
        String name = namespace == null || namespace.isBlank() ? "public" : namespace.trim();
        if (loginType == null || loginType.isBlank()) throw new IllegalArgumentException("Missing login type");
        return sha256(name.length() + ":" + name + ":" + loginType);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    public static String accountKey(String scope, long subject) {
        if (scope == null || !scope.matches("[A-Za-z0-9_-]{1,96}") || subject <= 0)
            throw new IllegalArgumentException("Invalid session scope");
        return "aha:iam:session:" + scope + ":" + subject;
    }

    public static String field(long tenant, String digest) {
        return "access:" + tenant + ":" + digest;
    }

    public static boolean permits(String value, UserInfoDetails identity, String scope,
                                  StringRedisTemplate redis, Clock clock) {
        return terminal(value, identity, scope, redis, clock) != null;
    }

    /** Only IAM's committed projection can identify the terminal. */
    public static Terminal terminal(String value, UserInfoDetails identity, String scope,
                                    StringRedisTemplate redis, Clock clock) {
        if (!isAccessToken(value) || scope == null || scope.isBlank() || redis == null || identity == null
                || !Boolean.TRUE.equals(identity.getEnabled()) || identity.getTenantId() == null
                || identity.getUserId() == null) return null;
        String entry = redis.<String, String>opsForHash().get(accountKey(scope, identity.getUserId()),
                field(identity.getTenantId(), sha256(value)));
        if (entry == null) return null;
        int separator = entry.indexOf(':');
        if (separator <= 0) return null;
        try {
            long expiresAt = Long.parseLong(entry.substring(separator + 1));
            return expiresAt > clock.instant().getEpochSecond()
                    ? Terminal.valueOf(entry.substring(0, separator)) : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    /** The token DAO may use an independent Redis database even when Spring exposes only a business template. */
    public static StringRedisTemplate authenticationRedis(SaTokenDao dao) {
        if (dao instanceof SaTokenDaoForRedisTemplate storage && storage.stringRedisTemplate != null) {
            return storage.stringRedisTemplate;
        }
        throw new IllegalStateException("Device sessions require the Sa-Token Redis connection");
    }

    public static Terminal checkCurrent(SecurityExtProperties properties) {
        String value = StpUtil.getTokenValue();
        if (value == null || value.isBlank()) return null;
        StpUtil.checkLogin();
        var logic = StpUtil.getStpLogic();
        var session = logic.getTokenSessionByToken(value, false);
        Object identity = session == null ? null : session.get(properties.getServer().getTokenInfoKey());
        if (identity instanceof UserInfoDetails info && info.getUserId() != null
                && Long.toString(info.getUserId()).equals(StpUtil.getLoginIdAsString())) {
            Terminal kind = terminal(value, info, properties.getServer().getDeviceSessionScope(),
                    authenticationRedis(logic.getSaTokenDao()), Clock.systemUTC());
            if (kind != null) return kind;
        }
        throw new NotLoginException(NotLoginException.INVALID_TOKEN_MESSAGE,
                StpUtil.getLoginType(), NotLoginException.INVALID_TOKEN);
    }
}
