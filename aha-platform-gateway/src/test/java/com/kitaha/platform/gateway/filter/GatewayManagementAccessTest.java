package com.kitaha.platform.gateway.filter;

import com.kitaha.framework.commons.JacksonUtils;
import com.kitaha.framework.commons.entity.Result;
import com.kitaha.platform.gateway.configuration.rule.LimitHelper;
import com.kitaha.platform.gateway.rest.LimitController;
import com.kitaha.platform.gateway.rest.domain.LimitRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.cloud.client.loadbalancer.reactive.RetryableLoadBalancerExchangeFilterFunction;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GatewayManagementAccessTest {
    private final RetryableLoadBalancerExchangeFilterFunction lb = mock(RetryableLoadBalancerExchangeFilterFunction.class);
    private final GatewayManagementAccess filter = new GatewayManagementAccess(lb);

    private int access(HttpMethod method, String path, boolean login) {
        var request = MockServerHttpRequest.method(method, path);
        if (login) request.header(HttpHeaders.AUTHORIZATION, "Bearer test");
        var exchange = MockServerWebExchange.from(request);
        filter.filter(exchange, ex -> {
            ex.getResponse().setStatusCode(HttpStatus.OK);
            return ex.getResponse().setComplete();
        }).block();
        if (path.startsWith("/gateway/") && exchange.getResponse().getStatusCode() == HttpStatus.OK) {
            assertEquals("1", exchange.getResponse().getHeaders().getFirst("X-Aha-Gateway-Management"));
        }
        return exchange.getResponse().getStatusCode().value();
    }

    private void permissions(String... codes) {
        doAnswer(call -> {
            ClientRequest request = call.getArgument(0);
            assertEquals("Bearer test", request.headers().getFirst(HttpHeaders.AUTHORIZATION));
            assertEquals("/token/func_permissions", request.url().getPath());
            return Mono.just(ClientResponse.create(HttpStatus.OK).header(HttpHeaders.CONTENT_TYPE, "application/json")
                    .body(JacksonUtils.toJson(Result.success(List.of(codes)))).build());
        }).when(lb).filter(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"routes,route","limits,limit","blacklist,blacklist"})
    void separatesPageAndWriteAccess(String resource, String scope) {
        String path = "/gateway/rules/" + resource;
        String page = "dev:gateway:" + scope;
        assertEquals(401, access(HttpMethod.GET, path, false));
        assertEquals(401, access(HttpMethod.DELETE, path + "/abc", false));
        verifyNoInteractions(lb);
        permissions(page + ":write");
        assertEquals(403, access(HttpMethod.GET, path, true));
        assertEquals(403, access(HttpMethod.POST, path, true));
        permissions(page);
        assertEquals(200, access(HttpMethod.GET, path, true));
        assertEquals(403, access(HttpMethod.PATCH, path + "/abc/true", true));
        assertEquals(403, access(HttpMethod.DELETE, path + "/abc", true));
        permissions(page, page + ":write");
        assertEquals(200, access(HttpMethod.GET, path, true));
        assertEquals(200, access(HttpMethod.POST, path, true));
        assertEquals(200, access(HttpMethod.DELETE, path + "/abc", true));
    }

    @Test
    void webFluxProtectsTheActualControllerAndBindsThePathId() {
        var limits = mock(LimitHelper.class);
        var client = WebTestClient.bindToController(new LimitController(limits)).webFilter(filter).build();
        var url = "/gateway/rules/limits";
        client.get().uri(url).exchange().expectStatus().isUnauthorized();
        permissions("dev:gateway:limit");
        client.post().uri(url).headers(h -> h.setBearerAuth("test")).bodyValue("{}")
                .exchange().expectStatus().isForbidden();
        verifyNoInteractions(limits);
        client.get().uri(url).headers(h -> h.setBearerAuth("test")).exchange().expectStatus().isOk()
                .expectHeader().valueEquals("X-Aha-Gateway-Management", "1")
                .expectBody().jsonPath("$.data.records").isArray();
        permissions("dev:gateway:limit", "dev:gateway:limit:write");
        client.put().uri(url + "/test-rule").headers(h -> h.setBearerAuth("test"))
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"id":"ignored","method":"GET","status":true,"path":"/demo/**","range":1,
                         "total":2,"startTime":"2026-01-02T01:00:00.000Z"}
                        """)
                .exchange().expectStatus().isOk().expectBody().jsonPath("$.code").isEqualTo(200);
        verify(limits).saveOrUpdate(argThat((LimitRule r) -> r.getId().equals("test-rule")
                && r.getStartTime().equals(java.time.Instant.parse("2026-01-02T01:00:00Z"))));
    }

    @Test
    void protectsDiscoveryAndFailsClosedWithoutInterceptingLogin() {
        assertEquals(200, access(HttpMethod.POST, "/iam/token/login", false));
        assertEquals(401, access(HttpMethod.GET, "/gateway/discoveries/dict", false));
        when(lb.filter(any(), any())).thenReturn(Mono.error(new IllegalStateException("offline")));
        assertEquals(503, access(HttpMethod.GET, "/gateway/rules/routes", true));
    }
}
