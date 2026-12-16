package com.kitaha.platform.gateway.filter;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class IamServiceEndpointFilterTest {
    @ParameterizedTest
    @CsvSource({
            "/iam,aha-platform-iam,POST,/opt-logs/listener,true",
            "/aha-platform-iam,aha-platform-iam,POST,/opt-logs/listener,true",
            "/iam,aha-platform-iam,GET,/opt-logs,false",
            "/iam,aha-platform-iam,POST,/users/lookup,true",
            "/aha-platform-iam,aha-platform-iam,POST,/users/register,true",
            "/iam,aha-platform-iam,POST,/users/42/password-reset,true",
            "/aha-platform-iam,aha-platform-iam,POST,/token/mobile-login,true",
            "/iam,aha-platform-iam,GET,/internal/oauth2/clients/abc,true",
            "/iam,aha-platform-iam,POST,/internal/device-sessions/challenge,true",
            "/iam,aha-platform-iam,POST,/internal/device-sessions/cancel,true",
            "/iam,aha-platform-iam,POST,/internal/device-sessions/prepare,true",
            "/aha-platform-iam,aha-platform-iam,POST,/internal/device-sessions/commit,true",
            "/et-platform-iam,et-platform-iam,GET,/internal/device-sessions/status,true",
            "/iam,aha-platform-iam,DELETE,/internal/device-sessions,true",
            "/iam,aha-platform-iam,GET,/token/sessions,false",
            "/iam,aha-platform-iam,POST,/token/device/refresh,false",
            "/other,other,POST,/internal/device-sessions/prepare,false",
            "/iam,aha-platform-iam,POST,/token/login,false",
            "/iam,aha-platform-iam,PUT,/users/42/reset-password,false",
            "/iam,aha-platform-iam,GET,/users/lookup,false",
            "/et-platform-iam,et-platform-iam,POST,/users/register,true",
            "/et-platform-iam,et-platform-iam,GET,/internal/oauth2/clients/abc,true",
            "/other,other,POST,/users/register,false"
    })
    void filtersTheRewrittenDownstreamRoute(String prefix, String service, String method, String path, boolean blocked) {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.method(HttpMethod.valueOf(method), prefix + path));
        exchange.getAttributes().put(ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR, URI.create("lb://" + service + path));
        var forwarded = new AtomicBoolean();
        new IamServiceEndpointFilter().filter(exchange, next -> {
            forwarded.set(true);
            return Mono.empty();
        }).block();
        assertEquals(!blocked, forwarded.get());
        if (blocked) {
            assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
        }
    }
}
