package com.kitaha.platform.iam.auth.session;

import com.kitaha.platform.iam.contract.session.DeviceSessionView;
import org.junit.jupiter.api.Test;

import static com.kitaha.platform.iam.auth.session.DeviceSessions.*;
import static com.kitaha.platform.iam.auth.session.DeviceSessions.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class DeviceSessionsTest {
    static final Owner OWNER = new Owner(1, 100);
    static final Owner OTHER_TENANT = new Owner(2, 100);
    static final Installation ONE = new Installation(OWNER, "aha-stock-desktop", digest(1));
    static final Installation TWO = new Installation(OWNER, "aha-stock-desktop", digest(2));
    static final Capacity ONE_SLOT = new Capacity(true, 1);
    static final Policy POLICY = new Policy(10, 30, 90, 5, 12);
    static final Grant FIRST = grant(ONE, 10);
    static final Digests INITIAL = pair(1);
    private DeviceSessions state = new DeviceSessions(Snapshot.empty(100), POLICY, 1000);

    static String id(int n) { return "test-operation-0000000000-" + n; }
    static String digest(int n) { return "%064x".formatted(n); }
    static Digests pair(int n) { return new Digests(digest(100 + n), digest(200 + n)); }
    static Grant grant(Installation installation, int n) {
        return new Grant(installation, id(n), digest(300 + n), "x".repeat(39) + "%04d".formatted(n));
    }

    private void advance(int seconds) {
        state = new DeviceSessions(state.snapshot(), POLICY, 1000 + seconds);
    }

    @Test
    void onlyTrustedStockChannelsShareManagement() {
        assertEquals(STOCK, SessionLifecycle.application("pc-web", "password"));
        assertEquals(STOCK, SessionLifecycle.application("mobile", "sms"));
        assertNotEquals(STOCK, SessionLifecycle.application("mobile", "password"));
        assertNotEquals(STOCK, SessionLifecycle.application("aha-admin-web", "password"));
        assertNotEquals(STOCK, SessionLifecycle.application("aha-stock", "password"));
    }

    @Test
    void expiredOrForgedBrowserCannotReplaceOrRevoke() {
        assertEquals(COMMITTED, state.publishWeb(OWNER, STOCK, digest(1), digest(2), 5,
                null, null, digest(3), digest(4), ONE_SLOT));
        assertEquals(STALE_SESSION, state.publishWeb(OWNER, STOCK, digest(5), digest(6), 5,
                digest(1), digest(9), digest(7), digest(8), ONE_SLOT));
        assertEquals(STALE_SESSION, state.publishWeb(OTHER_TENANT, STOCK, digest(5), digest(6), 5,
                digest(1), digest(2), digest(7), digest(8), ONE_SLOT));
        assertEquals(INVALID, state.revokeOther(OTHER_TENANT, digest(1), digest(2), digest(10)));
        assertEquals(1, state.count());
        advance(5);
        assertEquals(0, state.count());
        assertEquals(STALE_SESSION, state.publishWeb(OWNER, STOCK, digest(5), digest(6), 5,
                digest(1), digest(2), digest(7), digest(8), ONE_SLOT));
        assertEquals(COMMITTED, state.publishWeb(OWNER, STOCK, digest(5), digest(6), 5,
                null, null, digest(7), digest(8), ONE_SLOT));
        assertEquals(INVALID, state.revokeOther(OWNER, digest(1), digest(2), digest(5)));
        assertTrue(state.accepts(OWNER, digest(5), digest(6)));
    }

    private void login() {
        assertEquals(PREPARED, state.prepare(FIRST));
        assertEquals(COMMITTED, state.commit(FIRST, INITIAL, ONE_SLOT));
    }

    @Test
    void loweringLimitBlocksGrowthUntilBelowTheNewLimit() {
        login();
        var lowered = new Capacity(true, 5);
        for (int i = 0; i < 5; i++) {
            assertEquals(COMMITTED, state.publishWeb(OWNER, STOCK, digest(i), digest(i + 10), 100,
                    null, null, digest(i + 20), digest(i + 30), new Capacity(true, -1)));
        }
        assertEquals(6, state.count());
        var other = grant(TWO, 11);
        assertEquals(PREPARED, state.prepare(other));
        assertEquals(LIMIT_REACHED, state.commit(other, pair(2), lowered));
        var replacement = grant(ONE, 12);
        assertEquals(PREPARED, state.prepare(replacement));
        assertEquals(COMMITTED, state.commit(replacement, pair(3), lowered));
        assertFalse(state.accepts(OWNER, FIRST.ref(), INITIAL.access()));
        assertTrue(state.accepts(OWNER, replacement.ref(), pair(3).access()));
        assertEquals(1, state.snapshot().active().size());
        assertEquals(REVOKED, state.revoke(OWNER, digest(0)));
        assertEquals(LIMIT_REACHED, state.commit(other, pair(2), lowered));
        assertEquals(REVOKED, state.revoke(OWNER, digest(1)));
        assertEquals(COMMITTED, state.commit(other, pair(2), lowered));
        assertEquals(2, state.snapshot().active().size());
    }

    @Test
    void fullAccountAllowsOnlyExactReplacementAndNeverEvictsBrowser() {
        login();
        var other = grant(TWO, 11);
        state.prepare(other);
        assertEquals(LIMIT_REACHED, state.commit(other, pair(2), ONE_SLOT));
        var replacement = grant(ONE, 12);
        state.prepare(replacement);
        assertTrue(state.accepts(OWNER, FIRST.ref(), INITIAL.access()));
        assertFalse(state.accepts(OWNER, replacement.ref(), pair(3).access()));
        assertEquals(COMMITTED, state.commit(replacement, pair(3), ONE_SLOT));
        assertEquals(COMMITTED, state.commit(replacement, pair(4), ONE_SLOT));
        assertEquals(SUPERSEDED, state.status(FIRST));
        assertFalse(state.accepts(OWNER, FIRST.ref(), INITIAL.access()));
        assertTrue(state.accepts(OWNER, replacement.ref(), pair(3).access()));
        assertEquals(STALE_SESSION, state.revoke(OWNER, FIRST.ref()));
        assertEquals(1, state.snapshot().active().size());
    }

    @Test
    void cancelExpiryAndWrongProofPreserveExistingLogin() {
        login();
        var candidate = grant(ONE, 20);
        state.prepare(candidate);
        assertEquals(STALE_SESSION, state.commit(grant(TWO, 20), pair(2), ONE_SLOT));
        assertEquals(CANCELLED, state.cancel(candidate));
        assertEquals(CANCELLED, state.commit(candidate, pair(2), ONE_SLOT));
        var next = grant(ONE, 21);
        state.prepare(next);
        advance(5);
        assertEquals(EXPIRED, state.commit(next, pair(3), ONE_SLOT));
        assertTrue(state.accepts(OWNER, FIRST.ref(), INITIAL.access()));
    }

    @Test
    void staleTicketNeverRevivesAfterRevocationOrReset() {
        login();
        var candidate = grant(ONE, 22);
        state.prepare(candidate);
        assertEquals(REVOKED, state.revoke(OWNER, FIRST.ref()));
        assertEquals(SUPERSEDED, state.commit(candidate, pair(2), ONE_SLOT));
        var next = grant(ONE, 23);
        state.prepare(next);
        state.invalidate(OWNER);
        assertEquals(STALE_SESSION, state.commit(next, pair(3), ONE_SLOT));
        assertTrue(state.snapshot().active().isEmpty());
    }

    @Test
    void wrongOwnerOrClientCannotReplaceInspectOrRemove() {
        login();
        assertEquals(INVALID, state.prepare(grant(new Installation(new Owner(1, 200), "c", digest(1)), 11)));
        for (var other : new Installation[]{new Installation(OTHER_TENANT, ONE.clientId(), ONE.thumbprint()),
                new Installation(OWNER, "another-client", ONE.thumbprint())}) {
            var request = grant(other, other.owner().equals(OWNER) ? 12 : 13);
            state.prepare(request);
            assertEquals(LIMIT_REACHED, state.commit(request, pair(2), ONE_SLOT));
            assertEquals(STALE_SESSION, state.rotate(other, FIRST.ref(), id(1), INITIAL.refresh(), pair(2)));
        }
        assertEquals(STALE_SESSION, state.revoke(OTHER_TENANT, FIRST.ref()));
        assertTrue(state.list(OTHER_TENANT, INITIAL.access(), STOCK).isEmpty());
        assertFalse(state.accepts(OTHER_TENANT, FIRST.ref(), INITIAL.access()));
    }

    @Test
    void capacityCheckedAtCommitAndAuthorizationCannotBeReused() {
        state.prepare(FIRST);
        assertEquals(CONFLICT, state.prepare(new Grant(ONE, id(9), FIRST.authorizationDigest(), id(20))));
        assertEquals(LIMIT_REACHED, state.commit(FIRST, INITIAL, new Capacity(false, 3)));
        assertEquals(COMMITTED, state.publishWeb(OWNER, STOCK, digest(9), digest(10), 100,
                null, null, digest(20), digest(30), ONE_SLOT));
        assertEquals(LIMIT_REACHED, state.commit(FIRST, INITIAL, ONE_SLOT));
        assertEquals(COMMITTED, state.commit(FIRST, INITIAL, new Capacity(true, -1)));
        assertEquals(COMMITTED, state.cancel(FIRST));
    }

    @Test
    void rotationRetryOnlyRestoresTheOriginalOutcome() {
        login();
        advance(10);
        assertFalse(state.accepts(OWNER, FIRST.ref(), INITIAL.access()));
        assertEquals(ROTATED, state.rotate(ONE, FIRST.ref(), id(30), INITIAL.refresh(), pair(2)));
        assertEquals(RETRIED, state.rotate(ONE, FIRST.ref(), id(30), INITIAL.refresh(), pair(3)));
        assertEquals(STALE_SESSION, state.logout(OWNER, FIRST.ref(), INITIAL.access()));
        assertEquals(INVALID, state.rotate(ONE, FIRST.ref(), id(32), digest(777), pair(5)));
        assertTrue(state.accepts(OWNER, FIRST.ref(), pair(2).access()));
        assertEquals(1, state.snapshot().active().get(FIRST.ref()).sequence());
        assertEquals(REPLAY, state.rotate(ONE, FIRST.ref(), id(31), INITIAL.refresh(), pair(4)));
        assertFalse(state.accepts(OWNER, FIRST.ref(), pair(2).access()));
    }

    @Test
    void retryOutsideWindowCannotRecoverOrReplace() {
        login();
        state.rotate(ONE, FIRST.ref(), id(20), INITIAL.refresh(), pair(2));
        advance(12);
        assertEquals(STALE_SESSION, state.rotate(ONE, FIRST.ref(), id(20), INITIAL.refresh(), pair(3)));
        assertEquals(1, state.snapshot().active().size());
        advance(30);
        assertEquals(STALE_SESSION, state.rotate(ONE, FIRST.ref(), id(21), pair(2).refresh(), pair(3)));
        assertEquals(0, state.snapshot().expiresAt());
    }

    @Test
    void absoluteExpiryCannotBeExtendedByRotation() {
        login();
        int i = 1;
        for (int second : new int[]{25, 50, 75, 89}) {
            advance(second);
            assertEquals(ROTATED, state.rotate(ONE, FIRST.ref(), id(i), pair(i).refresh(), pair(i + 1)));
            i++;
        }
        assertEquals(1090, state.snapshot().active().get(FIRST.ref()).accessUntil());
        advance(90);
        assertTrue(state.snapshot().active().isEmpty());
    }

    @Test
    void firstLoginRaceCannotResurrectLoserAfterWinnerLogsOut() {
        var rival = grant(ONE, 50);
        state.prepare(rival);
        login();
        assertEquals(REVOKED, state.logout(OWNER, FIRST.ref(), INITIAL.access()));
        assertEquals(SUPERSEDED, state.commit(rival, pair(2), ONE_SLOT));
    }

    @Test
    void onlyOtherSessionsAreRevocable() {
        login();
        var other = grant(TWO, 42);
        state.prepare(other);
        state.commit(other, pair(2), new Capacity(true, 2));
        var views = state.list(OWNER, INITIAL.access(), STOCK);
        assertEquals(2, views.size());
        assertEquals(1, views.stream().filter(DeviceSessionView::revocable).count());
        assertTrue(views.stream().anyMatch(v -> v.current() && !v.revocable() && v.sessionRef().equals(FIRST.ref())));
        assertFalse(views.toString().contains(INITIAL.access()));
        assertFalse(state.snapshot().toString().contains(ONE.thumbprint()));
    }
}
