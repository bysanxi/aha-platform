package com.kitaha.platform.iam.auth.session;

import java.security.PublicKey;
import java.util.Objects;
import java.util.function.Supplier;

import static com.kitaha.platform.iam.auth.session.DeviceSessions.*;
import static com.kitaha.platform.iam.auth.session.DeviceSessions.Result.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.Action.*;

/**
 * IAM-only orchestration. The business authorization, owner and key binding
 * must come from a trusted grant or persisted login, never from an HTTP body.
 */
final class DeviceSessionExchange {
    private final RedisDeviceSessionStore store;
    private final InstallationProof proofs;
    private final RefreshRecovery recovery;
    private final Authority authority;

    /** Revalidate identity and serialize with other issuance paths. No external calls inside Redis CAS. */
    interface Authority {
        <T> T guarded(Owner owner, Supplier<T> command);
        void checkGrant(Installation installation, String authorizationDigest);
        void verifyBrowser(DeviceSessions state, Owner owner);
        Capacity capacity(Owner owner);
        Reservation reserve(Installation installation, String ref, boolean renewal);
    }

    /** A provisional access credential must remain unusable until its digest is current. */
    interface Reservation extends AutoCloseable {
        String token();
        void published();
        @Override void close();
    }

    private record Previous(Result result, String successorDigest, long sequence) {
        @Override public String toString() { return "[previous refresh]"; }
    }

    record Response(Result result, String ref, String access, String refresh, String encryptedRefresh,
                    Long sequence, Long expiresAt) {
        static Response status(Result result) {
            return new Response(result, null, null, null, null, null, null);
        }
        @Override public String toString() { return "Device exchange [" + result + "]"; }
    }

    DeviceSessionExchange(RedisDeviceSessionStore store, InstallationProof proofs,
                          RefreshRecovery recovery, Authority authority) {
        this.store = Objects.requireNonNull(store);
        this.proofs = Objects.requireNonNull(proofs);
        this.recovery = Objects.requireNonNull(recovery);
        this.authority = Objects.requireNonNull(authority);
    }

    Response prepare(Installation installation, String operation, String authDigest, String proof) {
        verify(installation, PREPARE, operation, null, authDigest, proof);
        return authority.guarded(installation.owner(), () -> {
            authority.checkGrant(installation, authDigest);
            var candidate = new Grant(installation, operation, authDigest, randomId());
            String refresh = randomId();
            String staged = digest(refresh);
            return store.update(installation.owner().userId(), state -> {
                authority.verifyBrowser(state, installation.owner());
                Result result = state.prepare(candidate, staged);
                if (result != PREPARED) return Response.status(result);
                var ticket = state.snapshot().tickets().get(operation);
                return new Response(result, candidate.ref(), null, refresh, null, null, ticket.expires());
            });
        });
    }

    Response inspect(Grant grant, Action action, String proof) {
        if (action != STATUS && action != CANCEL) throw new IllegalArgumentException();
        verify(grant.installation(), action, grant.operationId(), grant.ref(), grant.authorizationDigest(), proof);
        return store.update(grant.installation().owner().userId(), state ->
                Response.status(action == STATUS ? state.status(grant) : state.cancel(grant)));
    }

    Response commit(Grant grant, String stagedDigest, String proof) {
        String staged = java.util.HexFormat.of().formatHex(decode(stagedDigest, 32));
        if (!CLIENT.equals(grant.installation().clientId())) throw new InvalidProof();
        proofs.verify(proof, new Binding(COMMIT, grant.operationId(), grant.ref(), grant.authorizationDigest(),
                grant.installation().thumbprint()), stagedDigest);
        Owner owner = grant.installation().owner();
        return authority.guarded(owner, () -> {
            Result ready = store.update(owner.userId(), state -> {
                Result status = state.status(grant);
                if (status != PREPARED) return status;
                return staged.equals(state.snapshot().tickets().get(grant.operationId()).stagedRefresh()) ? PREPARED : INVALID;
            });
            if (ready != PREPARED) return Response.status(ready);
            authority.checkGrant(grant.installation(), grant.authorizationDigest());
            Capacity capacity = authority.capacity(owner);
            Result permission = store.update(owner.userId(), state -> {
                Result status = state.status(grant);
                if (status != PREPARED) return status;
                var snapshot = state.snapshot();
                boolean replaces = snapshot.tickets().get(grant.operationId()).priorRef() != null;
                return capacity.permits(state.count(), replaces) ? PREPARED : LIMIT_REACHED;
            });
            if (permission != PREPARED) return Response.status(permission);
            try (var reservation = authority.reserve(grant.installation(), grant.ref(), false)) {
                String token = reservation.token();
                Digests hashes = new Digests(digest(token), staged);
                Response reply = store.update(owner.userId(), state -> {
                    Result status = state.status(grant);
                    if (status != PREPARED) return Response.status(status);
                    authority.verifyBrowser(state, owner);
                    Result result = state.commit(grant, hashes, capacity);
                    if (result != COMMITTED) return Response.status(result);
                    var login = state.snapshot().active().get(grant.ref());
                    return new Response(result, grant.ref(), token, null, null, login.sequence(), login.accessUntil());
                });
                if (reply.access != null) reservation.published();
                return reply;
            }
        });
    }

    Response refresh(Installation installation, String ref, String operation, String presented, String proof) {
        decode(presented, 32);
        String old = digest(presented);
        PublicKey key = verify(installation, REFRESH, operation, ref, old, proof);
        long subject = installation.owner().userId();
        return authority.guarded(installation.owner(), () -> {
            if (!authority.capacity(installation.owner()).concurrent()) return Response.status(LIMIT_REACHED);
            // Never reserve access or create recovery material for a replay or unknown credential.
            Previous prior = store.update(subject, state -> {
                Login login = state.snapshot().active().get(ref);
                if (login == null || !login.installation().equals(installation)) return new Previous(STALE_SESSION, null, 0);
                if (login.digests().refresh().equals(old)) return null;
                Result outcome = state.rotate(installation, ref, operation, old, login.digests());
                return new Previous(outcome, login.digests().refresh(), login.sequence());
            });
            if (prior != null) {
                if (prior.result != RETRIED) return Response.status(prior.result);
                String encrypted = recovery.encrypted(prior.successorDigest, key);
                if (encrypted == null) return Response.status(STALE_SESSION);
                return new Response(RETRIED, ref, null, null, encrypted, prior.sequence, null);
            }
            String successor = randomId();
            recovery.stage(successor, key, operation, ref);
            try (var reservation = authority.reserve(installation, ref, true)) {
                String token = reservation.token();
                Digests next = new Digests(digest(token), digest(successor));
                Response reply = store.update(subject, state -> {
                    Result result = state.rotate(installation, ref, operation, old, next);
                    if (result != ROTATED) return Response.status(result);
                    var login = state.snapshot().active().get(ref);
                    return new Response(result, ref, token, successor, null, login.sequence(), login.accessUntil());
                });
                if (reply.access != null) reservation.published();
                return reply;
            }
        });
    }

    private PublicKey verify(Installation installation, Action action, String operation, String ref, String digest, String proof) {
        if (!CLIENT.equals(installation.clientId())) throw new InvalidProof();
        return proofs.verify(proof, new Binding(action, operation, ref, digest, installation.thumbprint()));
    }
}
