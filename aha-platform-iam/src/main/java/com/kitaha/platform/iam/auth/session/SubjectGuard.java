package com.kitaha.platform.iam.auth.session;

import cn.dev33.satoken.stp.StpLogic;
import org.redisson.api.RedissonClient;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** All IAM issuance paths use the actual Sa subject, including shared web terminals. */
final class SubjectGuard {
    static <T> T execute(RedissonClient redis, String scope, long subject, Supplier<T> work) {
        var lock = redis.getLock("aha:iam:issuance:" + scope + ":" + subject);
        try {
            if (!lock.tryLock(3, TimeUnit.SECONDS)) throw new IllegalStateException("Account busy");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Account operation interrupted");
        }
        try {
            return work.get();
        } finally {
            lock.unlock();
        }
    }

    static List<String> terminals(StpLogic logic, long subject) {
        return logic.getTokenValueListByLoginId(subject).stream().distinct()
                .filter(t -> t != null && !t.isBlank())
                .filter(t -> Long.toString(subject).equals(String.valueOf(logic.getLoginIdByToken(t))))
                .toList();
    }

    static DeviceSessions.Capacity capacity(StpLogic logic) {
        var settings = logic.createSaLoginParameter();
        return new DeviceSessions.Capacity(Boolean.TRUE.equals(settings.getIsConcurrent()), settings.getMaxLoginCount());
    }

    private SubjectGuard() {}
}
