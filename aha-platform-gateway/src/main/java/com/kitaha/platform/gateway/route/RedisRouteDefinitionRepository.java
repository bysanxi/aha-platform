package com.kitaha.platform.gateway.route;

import com.kitaha.framework.commons.JacksonUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionRepository;
import org.springframework.cloud.gateway.support.NotFoundException;
import org.springframework.data.redis.core.StringRedisTemplate;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Map;

@RequiredArgsConstructor
public class RedisRouteDefinitionRepository implements RouteDefinitionRepository {
    private static final String KEY = "gateway_dynamic_route";
    private final StringRedisTemplate redisTemplate;

    // Read one consistent snapshot. A concurrent delete cannot turn an enumerated ID into a null route.
    Map<String, String> snapshot() {
        return redisTemplate.<String, String>opsForHash().entries(KEY);
    }

    @Override
    public Flux<RouteDefinition> getRouteDefinitions() {
        return Flux.defer(() -> Flux.fromIterable(snapshot().values()))
                .map(json -> JacksonUtils.toBean(json, RouteDefinition.class));
    }

    void put(RouteDefinition route) {
        redisTemplate.opsForHash().put(KEY, route.getId(), JacksonUtils.toJson(route));
    }

    boolean remove(String id) {
        return redisTemplate.opsForHash().delete(KEY, id) == 1L;
    }

    @Override
    public Mono<Void> save(Mono<RouteDefinition> route) {
        return route.doOnNext(this::put).then();
    }

    @Override
    public Mono<Void> delete(Mono<String> routeId) {
        return routeId.doOnNext(id -> {
            if (!remove(id)) throw new NotFoundException("Route definition not found: " + id);
        }).then();
    }
}
