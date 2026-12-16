package com.kitaha.platform.iam.auth.session;

import com.kitaha.platform.iam.contract.session.DeviceSessionView;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * One Sa login subject per snapshot. Callers must supply verified identities and
 * SHA-256 digests, never raw credentials. No network or issuance side effects here.
 */
final class DeviceSessions {
    enum Result { PREPARED, COMMITTED, SUPERSEDED, CANCELLED, EXPIRED, STALE_SESSION, CONFLICT,
        LIMIT_REACHED, ROTATED, RETRIED, REVOKED, REPLAY, INVALID }

    record Owner(long tenantId, long userId) {
        Owner {
            if (tenantId <= 0 || userId <= 0) throw new IllegalArgumentException();
        }
    }

    record Installation(Owner owner, String clientId, String thumbprint) {
        Installation {
            Objects.requireNonNull(owner);
            if (clientId == null || clientId.isBlank()) throw new IllegalArgumentException();
            requireDigest(thumbprint);
        }
    }

    record Digests(String access, String refresh) {
        Digests {
            requireDigest(access);
            requireDigest(refresh);
            if (access.equals(refresh)) throw new IllegalArgumentException();
        }
        @Override public String toString() { return "[redacted]"; }
    }

    /** Built by IAM, not deserialized from the public request. */
    record Grant(Installation installation, String operationId, String authorizationDigest, String ref) {
        Grant {
            Objects.requireNonNull(installation);
            requireId(operationId);
            requireDigest(authorizationDigest);
            requireId(ref);
        }
        @Override public String toString() { return "[redacted grant]"; }
    }

    record Policy(long access, long idle, long absolute, long candidate, long recovery) {
        Policy {
            if (access <= 0 || idle < access || absolute < idle || candidate <= 0 || recovery <= 0)
                throw new IllegalArgumentException("Invalid session lifetime");
        }
        static Policy defaults() {
            return new Policy(Duration.ofHours(2).toSeconds(), Duration.ofDays(30).toSeconds(),
                    Duration.ofDays(90).toSeconds(), 120, 300);
        }
    }

    record Capacity(boolean concurrent, int maximum) {
        static final int UNLIMITED = -1;

        Capacity {
            validateMaximum(maximum);
        }

        static void validateMaximum(int maximum) {
            if (maximum != UNLIMITED && maximum <= 0) {
                throw new IllegalArgumentException("sa-token.max-login-count must be -1 or a positive integer");
            }
        }

        boolean permits(int managed, boolean replacing) {
            // A lower limit blocks only growth. A verified replacement keeps the same number of logins.
            return concurrent && (replacing || maximum == UNLIMITED || managed < maximum);
        }
    }

    record Ticket(Grant grant, String priorRef, Result state, long expires, long forgetAfter, String stagedRefresh) {
        Ticket complete(Result outcome, long now, Policy policy) {
            return new Ticket(grant, priorRef, outcome, expires, Math.addExact(now, policy.recovery), null);
        }
    }

    record Used(String operationId, long sequence, long recoverUntil) {}

    record Login(Installation installation, Digests digests, long sequence, long accessUntil,
                 long idleUntil, long absoluteUntil, long lastActive, Map<String, Used> used) {
        @Override public String toString() { return "[redacted login]"; }
    }

    static final String STOCK = "aha-stock";

    record Browser(Owner owner, String application, String access, long created, long expires) {
        @Override public String toString() { return "[redacted web session]"; }
    }

    record Receipt(String binding, String ref, long expires) {
        @Override public String toString() { return "[redacted receipt]"; }
    }

    record Snapshot(long subject, Map<String, Ticket> tickets, Map<String, Login> active,
                    Map<String, Browser> browsers, Map<String, Receipt> receipts) {
        Snapshot {
            if (subject <= 0) throw new IllegalArgumentException();
            tickets = Map.copyOf(tickets);
            active = Map.copyOf(active);
            browsers = Map.copyOf(browsers);
            receipts = Map.copyOf(receipts);
        }
        static Snapshot empty(long subject) { return new Snapshot(subject, Map.of(), Map.of(), Map.of(), Map.of()); }
        long expiresAt() {
            long expiry = 0;
            for (Ticket ticket : tickets.values()) expiry = Math.max(expiry, ticket.forgetAfter);
            for (Login login : active.values()) expiry = Math.max(expiry, login.idleUntil);
            for (Browser web : browsers.values()) expiry = Math.max(expiry, web.expires);
            for (Receipt receipt : receipts.values()) expiry = Math.max(expiry, receipt.expires);
            return expiry;
        }
        @Override public String toString() { return "[redacted snapshot]"; }
    }

    private final long subject;
    private final Policy policy;
    private final long now;
    private final Map<String, Ticket> tickets;
    private final Map<String, Login> active;
    private final Map<String, Browser> browsers;
    private final Map<String, Receipt> receipts;

    DeviceSessions(Snapshot source, Policy policy, long now) {
        this.subject = source.subject;
        this.policy = Objects.requireNonNull(policy);
        this.now = now;
        this.tickets = new HashMap<>(source.tickets);
        this.active = new HashMap<>(source.active);
        this.browsers = new HashMap<>(source.browsers);
        this.receipts = new HashMap<>(source.receipts);
        browsers.values().removeIf(b -> b.expires <= now);
        receipts.values().removeIf(r -> r.expires <= now);
        tickets.values().removeIf(t -> t.forgetAfter <= now);
        active.values().removeIf(l -> l.idleUntil <= now || l.absoluteUntil <= now);
    }

    Snapshot snapshot() { return new Snapshot(subject, tickets, active, browsers, receipts); }

    boolean registered(String ref) { return active.containsKey(ref) || browsers.containsKey(ref); }

    int count() { return active.size() + browsers.size(); }

    boolean stockBrowser(Owner owner, String access) {
        return browsers.values().stream().anyMatch(b -> b.owner.equals(owner)
                && STOCK.equals(b.application) && b.access.equals(access));
    }

    boolean matchesBrowser(Owner owner, String app, String ref, String access) {
        var browser = browsers.get(ref);
        return browser != null && browser.owner.equals(owner)
                && browser.application.equals(app) && browser.access.equals(access);
    }

    String application(Owner owner, String ref, String access) {
        if (!accepts(owner, ref, access)) return null;
        return browsers.containsKey(ref) ? browsers.get(ref).application : STOCK;
    }

    Receipt receipt(String operation) { return receipts.get(operation); }

    Result publishWeb(Owner owner, String application, String ref, String access, long ttl,
                      String previous, String proof, String operation, String binding, Capacity capacity) {
        if (owner.userId != subject || ttl == 0 || ttl < -1) return Result.INVALID;
        if (receipts.containsKey(operation) || registered(ref))
            return Result.CONFLICT;
        if (previous != null && !matchesBrowser(owner, application, previous, proof)) return Result.STALE_SESSION;
        if (!capacity.permits(count(), previous != null)) return Result.LIMIT_REACHED;
        if (previous != null) browsers.remove(previous);
        browsers.put(ref, new Browser(owner, application, access, now,
                ttl == -1 ? Long.MAX_VALUE : Math.addExact(now, ttl)));
        receipts.put(operation, new Receipt(binding, ref, now + 120));
        return Result.COMMITTED;
    }

    Result prepare(Grant grant) {
        return prepare(grant, null);
    }

    Result prepare(Grant grant, String stagedRefresh) {
        if (stagedRefresh != null) requireDigest(stagedRefresh);
        if (grant.installation.owner.userId != subject) return Result.INVALID;
        if (tickets.containsKey(grant.operationId)) return status(grant);
        if (registered(grant.ref) || tickets.values().stream().anyMatch(t ->
                t.grant.ref.equals(grant.ref) || t.grant.authorizationDigest.equals(grant.authorizationDigest))) {
            return Result.CONFLICT;
        }
        // Bound simultaneous abandoned handoffs independently of the login quota.
        if (tickets.size() >= 128 || tickets.values().stream()
                .filter(t -> t.state == Result.PREPARED && t.expires > now).count() >= 8) return Result.CONFLICT;
        long expiry = Math.addExact(now, policy.candidate);
        tickets.put(grant.operationId, new Ticket(grant, currentRef(grant.installation), Result.PREPARED,
                expiry, Math.addExact(expiry, policy.recovery), stagedRefresh));
        return Result.PREPARED;
    }

    Result status(Grant grant) {
        Ticket ticket = tickets.get(grant.operationId);
        if (ticket == null || !ticket.grant.equals(grant)) return Result.STALE_SESSION;
        if (ticket.state == Result.COMMITTED && !active.containsKey(grant.ref)) return Result.SUPERSEDED;
        if (ticket.state == Result.PREPARED) {
            if (ticket.expires <= now) return Result.EXPIRED;
            if (!Objects.equals(ticket.priorRef, currentRef(grant.installation))) return Result.SUPERSEDED;
        }
        return ticket.state;
    }

    Result cancel(Grant grant) {
        Result result = status(grant);
        if (result != Result.PREPARED) return result;
        tickets.put(grant.operationId, tickets.get(grant.operationId).complete(Result.CANCELLED, now, policy));
        return Result.CANCELLED;
    }

    Result commit(Grant grant, Digests digests, Capacity capacity) {
        Result result = status(grant);
        if (result != Result.PREPARED) return result;
        Ticket ticket = tickets.get(grant.operationId);
        if (ticket.stagedRefresh != null && !ticket.stagedRefresh.equals(digests.refresh)) return Result.INVALID;
        if (!capacity.permits(count(), ticket.priorRef != null)) return Result.LIMIT_REACHED;
        if (inUse(digests)) return Result.CONFLICT;
        long end = Math.addExact(now, policy.absolute);
        Login login = login(grant.installation, digests, 0, end, Map.of());
        if (ticket.priorRef != null) active.remove(ticket.priorRef);
        active.put(grant.ref, login);
        tickets.put(grant.operationId, ticket.complete(Result.COMMITTED, now, policy));
        // Invalidate competing candidates even if the new login gets revoked before their commit.
        tickets.replaceAll((id, t) -> t.state == Result.PREPARED && t.grant.installation.equals(grant.installation)
                ? t.complete(Result.SUPERSEDED, now, policy) : t);
        return Result.COMMITTED;
    }

    Result rotate(Installation installation, String ref, String operationId, String presented, Digests next) {
        requireId(operationId);
        requireDigest(presented);
        Login login = active.get(ref);
        if (login == null || !login.installation.equals(installation)) return Result.STALE_SESSION;
        Used previous = login.used.get(presented);
        if (previous != null) {
            if (previous.operationId.equals(operationId)) {
                return previous.sequence == login.sequence && previous.recoverUntil > now
                        ? Result.RETRIED : Result.STALE_SESSION;
            }
            revoke(installation.owner, ref);
            return Result.REPLAY;
        }
        if (!login.digests.refresh.equals(presented)) return Result.INVALID;
        // Never discard consumed digests to make space. Require a new authorization at the bound.
        if (login.used.size() >= 2048) return Result.LIMIT_REACHED;
        if (inUse(next) || login.used.values().stream().anyMatch(u -> u.operationId.equals(operationId)))
            return Result.CONFLICT;
        var history = new HashMap<>(login.used);
        history.put(presented, new Used(operationId, login.sequence + 1, Math.addExact(now, policy.recovery)));
        active.put(ref, login(installation, next, login.sequence + 1, login.absoluteUntil, Map.copyOf(history)));
        return Result.ROTATED;
    }

    boolean accepts(Owner owner, String ref, String accessDigest) {
        Browser browser = browsers.get(ref);
        if (browser != null) return browser.owner.equals(owner) && browser.access.equals(accessDigest);
        Login login = active.get(ref);
        return login != null && login.installation.owner.equals(owner) && login.accessUntil > now
                && login.digests.access.equals(accessDigest);
    }

    Result revokeOther(Owner owner, String caller, String access, String target) {
        String app = application(owner, caller, access);
        if (app == null || caller.equals(target)) return Result.INVALID;
        Browser web = browsers.get(target);
        if (!app.equals(web == null ? STOCK : web.application)) return Result.STALE_SESSION;
        return revoke(owner, target);
    }

    Result revoke(Owner owner, String ref) {
        Browser web = browsers.get(ref);
        if (web != null && web.owner.equals(owner)) {
            browsers.remove(ref);
            return Result.REVOKED;
        }
        Login login = active.get(ref);
        if (login == null || !login.installation.owner.equals(owner)) return Result.STALE_SESSION;
        active.remove(ref);
        tickets.replaceAll((id, t) -> t.state == Result.PREPARED && ref.equals(t.priorRef)
                ? t.complete(Result.SUPERSEDED, now, policy) : t);
        return Result.REVOKED;
    }

    Result logout(Owner owner, String ref, String accessDigest) {
        return accepts(owner, ref, accessDigest) ? revoke(owner, ref) : Result.STALE_SESSION;
    }

    void invalidate(Owner owner) {
        browsers.values().removeIf(b -> b.owner.equals(owner));
        active.values().removeIf(l -> l.installation.owner.equals(owner));
        tickets.values().removeIf(t -> t.grant.installation.owner.equals(owner));
    }

    List<DeviceSessionView> list(Owner owner, String callerAccessDigest, String app) {
        var rows = new ArrayList<DeviceSessionView>();
        if (STOCK.equals(app)) active.forEach((ref, login) -> {
            if (!login.installation.owner.equals(owner)) return;
            boolean current = accepts(owner, ref, callerAccessDigest);
            rows.add(new DeviceSessionView(ref, DeviceSessionView.Kind.DESKTOP, "Aha Stock Desktop",
                    Instant.ofEpochSecond(login.lastActive), current, !current));
        });
        browsers.forEach((ref, web) -> {
            if (!web.owner.equals(owner) || !web.application.equals(app)) return;
            boolean current = web.access.equals(callerAccessDigest);
            String label = switch (app) {
                case STOCK -> "Aha Stock Web";
                case "client:aha-admin-web" -> "Aha Platform Web";
                default -> "Web";
            };
            rows.add(new DeviceSessionView(ref, DeviceSessionView.Kind.WEB, label,
                    Instant.ofEpochSecond(web.created), current, !current));
        });
        rows.sort(Comparator.comparing(DeviceSessionView::current).reversed()
                .thenComparing(DeviceSessionView::lastActiveAt, Comparator.reverseOrder())
                .thenComparing(DeviceSessionView::sessionRef));
        return List.copyOf(rows);
    }

    private Login login(Installation installation, Digests digests, long sequence, long end, Map<String, Used> used) {
        return new Login(installation, digests, sequence, Math.min(end, Math.addExact(now, policy.access)),
                Math.min(end, Math.addExact(now, policy.idle)), end, now, used);
    }

    private String currentRef(Installation target) {
        return active.entrySet().stream().filter(e -> e.getValue().installation.equals(target))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private boolean inUse(Digests next) {
        return active.values().stream().anyMatch(l -> l.digests.access.equals(next.access)
                || l.digests.refresh.equals(next.refresh) || l.used.containsKey(next.refresh)
                || l.digests.access.equals(next.refresh) || l.digests.refresh.equals(next.access)
                || l.used.containsKey(next.access));
    }

    private static void requireDigest(String value) {
        if (value == null || !value.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid digest");
    }

    private static void requireId(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_-]{22,128}")) throw new IllegalArgumentException("Invalid id");
    }
}
