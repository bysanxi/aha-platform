package com.kitaha.platform.iam.auth.service;

import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.platform.iam.auth.domain.entity.RegisteredClient;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static com.kitaha.platform.iam.auth.service.PasswordLoginService.validateRegistration;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordLoginServiceTest {
    private final Instant now = Instant.parse("2026-12-16T00:00:00Z");

    private RegisteredClient web() {
        return RegisteredClient.builder().clientAuthenticationMethods("none")
                .grantTypes("password").status(true).build();
    }

    @Test
    void onlyExplicitPublicPasswordClientsCanOmitSecret() {
        var client = web();
        validateRegistration(client, null, now);
        reject(client, "unexpected");
        client.setClientSecret("test-only");
        reject(client, null);
        reject(client, "test-only");
        client.setClientAuthenticationMethods(null);
        reject(client, null);
        reject(client, " ");
        reject(client, "wrong");
        validateRegistration(client, "test-only", now);
        client.setGrantTypes("client_credentials");
        reject(client, "test-only");
    }

    @Test
    void rejectsInactiveUnknownAndMixedGrants() {
        reject(null, null);
        var client = web();
        client.setGrantTypes("password,client_credentials");
        reject(client, null);
        client = web();
        client.setStatus(false);
        reject(client, null);
        client = web();
        client.setClientIdIssuedAt(now.plusSeconds(1));
        reject(client, null);
        client.setClientIdIssuedAt(now);
        client.setClientSecretExpiresAt(now);
        reject(client, null);
    }

    private void reject(RegisteredClient client, String secret) {
        assertThrows(CheckedException.class, () -> validateRegistration(client, secret, now));
    }
}
