package com.kitaha.platform.gateway.configuration;

import com.kitaha.framework.commons.JacksonUtils;
import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.platform.gateway.configuration.rule.BlacklistHelper;
import com.kitaha.platform.gateway.configuration.rule.LimitHelper;
import com.kitaha.platform.gateway.filter.TrafficRuleFilter;
import com.kitaha.platform.gateway.rest.domain.LimitRule;
import org.springframework.cloud.gateway.config.GatewayProperties;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import java.net.InetSocketAddress;
import java.time.Instant;
import com.kitaha.platform.gateway.configuration.dynamic.DynamicRouteAutoConfiguration;
import com.kitaha.platform.gateway.configuration.rule.RouteRuleHelper;
import com.kitaha.platform.gateway.rest.domain.RouteRule;
import com.kitaha.platform.gateway.route.RedisRouteDefinitionRepository;
import com.kitaha.platform.gateway.route.RedisRouteDynamicGatewayService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.cloud.gateway.event.RefreshRoutesEvent;
import org.springframework.cloud.gateway.event.RefreshRoutesResultEvent;
import org.springframework.cloud.gateway.route.CachingRouteLocator;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RedisRouteSyncTest {
    private final Map<String, String> published = new HashMap<>();

    @SuppressWarnings("unchecked")
    private StringRedisTemplate client() {
        var redis = mock(StringRedisTemplate.class);
        HashOperations<String, String, String> hashes = mock(HashOperations.class);
        when(redis.<String, String>opsForHash()).thenReturn(hashes);
        when(hashes.entries("gateway_dynamic_route")).thenAnswer(call -> Map.copyOf(published));
        doAnswer(call -> {
            published.put(call.getArgument(1), call.getArgument(2));
            return null;
        }).when(hashes).put(eq("gateway_dynamic_route"), anyString(), anyString());
        when(hashes.delete(eq("gateway_dynamic_route"), anyString())).thenAnswer(call ->
                published.remove(call.getArgument(1)) == null ? 0L : 1L);
        return redis;
    }

    private final class Gateway {
        final RedisRouteDefinitionRepository repository = new RedisRouteDefinitionRepository(client());
        final CachingRouteLocator cache = new CachingRouteLocator(() -> repository.getRouteDefinitions()
                .map(def -> Route.async(def).predicate(exchange -> true).build()));
        final AtomicInteger events = new AtomicInteger();
        final RedisRouteDynamicGatewayService sync = new RedisRouteDynamicGatewayService(event -> {
            events.incrementAndGet();
            cache.onApplicationEvent((RefreshRoutesEvent) event);
        }, repository);

        Gateway() {
            cache.setApplicationEventPublisher(event -> sync.onRefreshResult((RefreshRoutesResultEvent) event));
            sync.reconcile();
        }

        List<String> targets() {
            return cache.getRoutes().map(route -> route.getUri().toString()).collectList().block();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "session.test.redisExecutable", matches = ".+")
    void springGatewaysObserveEachOtherWithoutManualRefresh(@TempDir Path dir) throws Exception {
        int port;
        try (var socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = socket.getLocalPort();
        }
        var config = new RedisStandaloneConfiguration("127.0.0.1", port);
        var secret = UUID.randomUUID().toString();
        config.setPassword(secret);
        var conf = dir.resolve("gateway.conf");
        Files.writeString(conf, "bind 127.0.0.1\nport " + port + "\nsave \"\"\nappendonly no\nrequirepass " + secret + "\n");
        var server = new ProcessBuilder(System.getProperty("session.test.redisExecutable"), conf.toString())
                .directory(dir.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            await().atMost(Duration.ofSeconds(5)).ignoreException(java.net.ConnectException.class).until(() -> {
                assertTrue(server.isAlive());
                try (var socket = new java.net.Socket("127.0.0.1", port)) {
                    return socket.isConnected();
                }
            });
            verifyPropagation(config);
        } finally {
            server.destroy();
            if (!server.waitFor(5, TimeUnit.SECONDS)) {
                assertTrue(server.destroyForcibly().waitFor(5, TimeUnit.SECONDS));
            }
            // Windows may briefly retain the child process working directory after process exit.
            Files.deleteIfExists(conf);
            await().atMost(Duration.ofSeconds(5)).ignoreException(java.nio.file.FileSystemException.class)
                    .until(() -> Files.deleteIfExists(dir) || Files.notExists(dir));
        }
    }

    private void verifyPropagation(RedisStandaloneConfiguration config) {
        try (var a = gateway(config); var b = gateway(config)) {
            var properties = new GatewayProperties();
            var initial = new RouteDefinition();
            initial.setId("initial");
            initial.setUri(URI.create("lb://test-service"));
            properties.setRoutes(List.of(initial));
            var discovery = mock(DiscoveryClient.class);
            var helper = new RouteRuleHelper(properties, a.getBean(StringRedisTemplate.class),
                    a.getBean(RedisRouteDynamicGatewayService.class), discovery);
            assertFalse(helper.query().getFirst().getDynamic());
            assertThrows(CheckedException.class, () -> helper.delete("initial"));
            var route = new RouteRule();
            route.setId("test-route");
            route.setUri("lb://test-service");
            route.setName("test-service");
            route.setOrder(1);
            var path = new RouteRule.Predicate();
            path.setName("Path");
            path.setArgs(List.of("/iam/**"));
            route.setPredicates(List.of(path));
            assertThrows(CheckedException.class, () -> helper.saveOrUpdate(route));
            path.setArgs(List.of("/demo/**"));
            helper.saveOrUpdate(route);
            assertFalse(helper.query().getFirst().getStatus());
            assertThrows(CheckedException.class, () -> helper.routeHandler(route.getId(), true));
            when(discovery.getServices()).thenReturn(List.of("test-service"));
            helper.routeHandler(route.getId(), true);
            assertTrue(helper.query().getFirst().getStatus());
            assertThrows(CheckedException.class, () -> helper.delete(route.getId()));
            assertThrows(CheckedException.class, () -> helper.saveOrUpdate(route));
            var first = a.getBean(CachingRouteLocator.class);
            var second = b.getBean(CachingRouteLocator.class);
            assertEquals(1L, first.getRoutes().count().block());
            await().atMost(Duration.ofSeconds(15)).until(() -> second.getRoutes().count().block() == 1);
            var redis = a.getBean(StringRedisTemplate.class);
            var bans = new BlacklistHelper(redis);
            var limits = new LimitHelper(redis, bans);
            var rule = new LimitRule();
            rule.setPath("/demo/**");
            rule.setStatus(true);
            rule.setMethod("GET");
            rule.setRange(1);
            rule.setTotal(2L);
            limits.saveOrUpdate(rule);
            assertEquals(200, request(a, "/demo/1", 1));
            assertEquals(200, request(b, "/demo/2", 1));
            try (var c = gateway(config)) {
                assertEquals(1L, c.getBean(CachingRouteLocator.class).getRoutes().count().block());
                assertEquals(429, request(c, "/demo/1", 1));
                assertEquals(200, request(c, "/other", 1));
                assertEquals(200, request(c, "/demo/1", 2));
                assertEquals(4L, limits.query().getFirst().getVisits());
                var key = "gateway:limit:window:" + rule.getId() + ":127.0.0.1";
                assertTrue(redis.getExpire(key) > 0 && redis.getExpire(key) <= 60);
                redis.expire(key, Duration.ofMillis(10));
                await().atMost(Duration.ofSeconds(3)).until(() -> !redis.hasKey(key));
                assertEquals(200, request(b, "/demo/1", 1));
                rule.setRange(0);
                rule.setTotal(1L);
                rule.setBlacklist(true);
                limits.saveOrUpdate(rule);
                assertEquals(200, request(a, "/demo/1", 1));
                assertEquals(429, request(b, "/demo/1", 2));
                limits.delete(rule.getId());
                assertEquals(403, request(c, "/demo/1", 2));
                assertEquals(200, request(c, "/demo/1", 1));
                assertEquals(200, request(c, "/other", 2));
                var ban = bans.query().getFirst();
                assertEquals(1L, ban.getVisits());
                ban.setMethod("POST");
                bans.saveOrUpdate(ban);
                assertEquals(200, request(b, "/demo/1", 2));
                ban.setMethod("ALL");
                ban.setStatus(false);
                bans.saveOrUpdate(ban);
                assertEquals(200, request(b, "/demo/1", 2));
                ban.setStatus(true);
                ban.setStartTime(null);
                ban.setEndTime(Instant.now().minusSeconds(5));
                bans.saveOrUpdate(ban);
                assertEquals(200, request(b, "/demo/1", 2));
                ban.setEndTime(null);
                bans.saveOrUpdate(ban);
                assertEquals(403, request(b, "/demo/1", 2));
                bans.delete(ban.getId());
                assertEquals(200, request(c, "/demo/1", 2));
            }
            helper.routeHandler(route.getId(), false);
            helper.delete(route.getId());
            assertEquals(List.of("initial"), helper.query().stream().map(RouteRule::getId).toList());
            await().atMost(Duration.ofSeconds(15)).until(() -> second.getRoutes().count().block() == 0);
        }
    }

    private int request(ApplicationContext context, String path, int source) {
        var redis = context.getBean(StringRedisTemplate.class);
        var bans = new BlacklistHelper(redis);
        var filter = new TrafficRuleFilter(bans, new LimitHelper(redis, bans));
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get(path)
                .remoteAddress(new InetSocketAddress("127.0.0." + source, 8080)));
        filter.filter(exchange, ex -> {
            ex.getResponse().setStatusCode(HttpStatus.OK);
            return ex.getResponse().setComplete();
        }).block();
        return exchange.getResponse().getStatusCode().value();
    }

    private AnnotationConfigApplicationContext gateway(RedisStandaloneConfiguration config) {
        var context = new AnnotationConfigApplicationContext();
        context.registerBean(LettuceConnectionFactory.class, () -> new LettuceConnectionFactory(config));
        context.registerBean(StringRedisTemplate.class,
                () -> new StringRedisTemplate(context.getBean(LettuceConnectionFactory.class)));
        context.register(DynamicRouteAutoConfiguration.class);
        context.registerBean(CachingRouteLocator.class, () -> new CachingRouteLocator(() ->
                context.getBean(RedisRouteDefinitionRepository.class).getRouteDefinitions()
                        .map(def -> Route.async(def).predicate(exchange -> true).build())));
        context.refresh();
        context.getBean(CachingRouteLocator.class).getRoutes().collectList().block();
        return context;
    }

    @Test
    void separateGatewayCachesConvergeAfterPublishUpdateAndDelete() {
        var first = new Gateway();
        var second = new Gateway();
        var route = new RouteDefinition();
        route.setId("test-route");
        route.setUri(URI.create("lb://service-a"));
        first.sync.saveOrUpdate(route);
        assertEquals(List.of("lb://service-a"), first.targets());
        assertEquals(List.of(), second.targets());
        second.sync.reconcile();
        assertEquals(first.targets(), second.targets());
        second.sync.reconcile();
        assertEquals(2, second.events.get());
        route.setUri(URI.create("lb://service-b"));
        second.sync.saveOrUpdate(route);
        first.sync.reconcile();
        assertEquals(List.of("lb://service-b"), first.targets());
        assertEquals(first.targets(), new Gateway().targets());
        first.sync.delete(route.getId());
        second.sync.reconcile();
        assertEquals(List.of(), second.targets());
        assertTrue(published.isEmpty());
    }

    @Test
    void failedRefreshIsRetriedEvenWithAnUnchangedSnapshot() {
        var instance = new Gateway();
        instance.sync.onRefreshResult(new RefreshRoutesResultEvent(instance, new IllegalStateException()));
        instance.sync.reconcile();
        instance.sync.reconcile();
        assertEquals(2, instance.events.get());
    }

    @Test
    void missingServiceInOneDiscoveryViewDoesNotUnpublishSharedRoute() {
        var redis = client();
        var rule = new RouteRule();
        rule.setId("test-route");
        rule.setName("service-a");
        rule.setStatus(true);
        when(redis.<String, String>opsForHash().entries("gateway:rule:route"))
                .thenReturn(Map.of(rule.getId(), JacksonUtils.toJson(rule)));
        var updates = mock(RedisRouteDynamicGatewayService.class);
        var helper = new RouteRuleHelper(new GatewayProperties(), redis, updates, mock(DiscoveryClient.class));
        when(redis.opsForHash().keys("gateway_dynamic_route")).thenReturn(java.util.Set.of(rule.getId()));
        var result = helper.query().getFirst();
        assertTrue(result.getStatus());
        assertFalse(result.getRegistered());
        verifyNoInteractions(updates);
    }
}
