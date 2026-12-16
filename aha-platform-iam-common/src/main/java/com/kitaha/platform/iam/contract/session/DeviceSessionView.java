package com.kitaha.platform.iam.contract.session;

import java.time.Instant;
import java.util.Objects;

/** Public view of one verified login, never a token or an installation identifier. */
public record DeviceSessionView(String sessionRef, Kind kind, String label, Instant lastActiveAt,
                                boolean current, boolean revocable) {
    public enum Kind { WEB, DESKTOP, MOBILE }

    public DeviceSessionView {
        Objects.requireNonNull(kind);
        if (label == null || label.isBlank()) {
            throw new IllegalArgumentException("Missing session label");
        }
        if (sessionRef == null || !sessionRef.matches("[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("Invalid session reference");
        }
        if (current) revocable = false;
    }
}
