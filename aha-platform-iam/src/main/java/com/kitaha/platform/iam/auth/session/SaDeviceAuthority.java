package com.kitaha.platform.iam.auth.session;

import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.kitaha.framework.security.configuration.ManagedDeviceAccess;
import com.kitaha.framework.security.domain.UserInfoDetails;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import org.redisson.api.RedissonClient;

import static com.kitaha.platform.iam.auth.session.DeviceSessions.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.*;

/** Explicitly assembled by IAM only after all dependent services support managed access checks. */
final class SaDeviceAuthority implements DeviceSessionExchange.Authority {
    private final StpLogic logic;
    private final RedissonClient locks;
    private final String scope;
    private final String infoKey;
    private final Accounts accounts;
    private final RedisDeviceSessionStore store;
    private final Policy policy;
    private final BrowserAuthorization browser;

    static final class ExpiredBrowser extends IllegalStateException { }
    static final class DisabledAccount extends IllegalStateException { }

    interface Accounts {
        UserInfoDetails current(Owner owner);
        void audit(UserInfoDetails info, String token, SaLoginParameter parameters);
    }

    /** From an already consumed, trusted business grant. Never built from a public request. */
    record BrowserAuthorization(Installation installation, String grantDigest, String browserDigest) {
        @Override public String toString() { return "[browser authorization]"; }
    }

    SaDeviceAuthority(StpLogic logic, RedissonClient locks, String scope, String infoKey, Accounts accounts,
                      RedisDeviceSessionStore store, Policy policy, BrowserAuthorization browser) {
        this.logic = Objects.requireNonNull(logic);
        this.locks = Objects.requireNonNull(locks);
        if (scope == null || !scope.matches("[A-Za-z0-9_-]{1,96}")) throw new IllegalArgumentException();
        this.scope = scope;
        this.infoKey = Objects.requireNonNull(infoKey);
        this.accounts = Objects.requireNonNull(accounts);
        this.store = Objects.requireNonNull(store);
        this.policy = Objects.requireNonNull(policy);
        this.browser = browser;
    }

    @Override
    public <T> T guarded(Owner owner, Supplier<T> command) {
        return SubjectGuard.execute(locks, scope, owner.userId(), () -> {
            try {
                if (logic.isDisable(owner.userId())) throw new DisabledAccount();
                T outcome = command.get();
                retireStale(owner);
                return outcome;
            } catch (DisabledAccount disabled) {
                store.update(owner.userId(), state -> {
                    state.invalidate(owner);
                    return null;
                });
                retireStale(owner);
                throw disabled;
            }
        });
    }

    @Override
    public void checkGrant(Installation installation, String authorizationDigest) {
        if (browser == null || !installation.equals(browser.installation)
                || !authorizationDigest.equals(browser.grantDigest)) throw new InvalidProof();
        Owner owner = installation.owner();
        for (String value : terminals(owner)) {
            if (!digest(value).equals(browser.browserDigest)) continue;
            String type = logic.getLoginDeviceTypeByToken(value);
            if (type == null || type.isBlank() || CLIENT.equals(type)) break;
            var session = logic.getTokenSessionByToken(value, false);
            if (session != null && session.get(infoKey) instanceof UserInfoDetails info && matches(info, owner)) return;
        }
        throw new ExpiredBrowser();
    }

    @Override
    public void verifyBrowser(DeviceSessions state, Owner owner) {
        if (browser == null || !state.stockBrowser(owner, browser.browserDigest)) throw new ExpiredBrowser();
    }

    @Override
    public Capacity capacity(Owner owner) {
        return SubjectGuard.capacity(logic);
    }

    private List<String> terminals(Owner owner) {
        return SubjectGuard.terminals(logic, owner.userId());
    }

    private void retireStale(Owner owner) {
        for (String value : terminals(owner)) {
            if (!ManagedDeviceAccess.isAccessToken(value)) continue;
            var session = logic.getTokenSessionByToken(value, false);
            if (session == null || !(session.get(infoKey) instanceof UserInfoDetails info) || !matches(info, owner)) continue;
            String ref = logic.getLoginDeviceIdByToken(value);
            boolean active = store.update(owner.userId(), state -> state.accepts(owner, ref, digest(value)));
            if (!active) logic.logoutByTokenValue(value);
        }
    }

    private boolean matches(UserInfoDetails info, Owner owner) {
        return Boolean.TRUE.equals(info.getEnabled()) && Objects.equals(info.getUserId(), owner.userId())
                && Objects.equals(info.getTenantId(), owner.tenantId());
    }

    @Override
    public DeviceSessionExchange.Reservation reserve(Installation installation, String ref, boolean renewal) {
        if (!CLIENT.equals(installation.clientId())) throw new InvalidProof();
        Owner owner = installation.owner();
        var info = accounts.current(owner);
        if (!matches(info, owner) || logic.isDisable(owner.userId())) throw new DisabledAccount();
        String value = ManagedDeviceAccess.ACCESS_TOKEN_PREFIX + randomId();
        var parameters = logic.createSaLoginParameter();
        if (!Boolean.TRUE.equals(parameters.getIsConcurrent())) throw new IllegalStateException("Concurrency disabled");
        // Only this provisional terminal skips Sa's automatic eviction. IAM enforces the real limit
        // under the account guard before staging and again in the atomic commit.
        parameters.setToken(value).setDeviceType(CLIENT).setDeviceId(ref).setIsShare(false)
                .setRightNowCreateTokenSession(true).setIsWriteHeader(false).setMaxLoginCount(-1)
                .setTimeout(policy.access());
        try {
            String issued = logic.createLoginSession(owner.userId(), parameters);
            if (!value.equals(issued)) throw new IllegalStateException("Unexpected credential");
            logic.getTokenSessionByToken(value, false).set(infoKey, info);
        } catch (RuntimeException error) {
            logic.logoutByTokenValue(value);
            throw new IllegalStateException("Cannot stage access");
        }
        return new DeviceSessionExchange.Reservation() {
            private boolean committed;
            @Override public String token() { return value; }
            @Override public void published() {
                committed = true;
                if (!renewal) accounts.audit(info, value, parameters);
            }
            @Override public void close() {
                if (!committed) logic.logoutByTokenValue(value);
            }
        };
    }
}
