package com.kitaha.platform.gateway.route;

import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.event.RefreshRoutesEvent;
import org.springframework.cloud.gateway.event.RefreshRoutesResultEvent;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.Map;

@RequiredArgsConstructor
public class RedisRouteDynamicGatewayService {
    private final ApplicationEventPublisher publisher;
    private final RedisRouteDefinitionRepository repository;
    private volatile Map<String, String> observed;

    public void saveOrUpdate(RouteDefinition route) {
        repository.put(route);
        reconcile();
    }

    public void delete(String id) {
        repository.remove(id);
        reconcile();
    }

    // Spring events stay inside one JVM. Each gateway independently reconciles the small published route set.
    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    public synchronized void reconcile() {
        var current = repository.snapshot();
        if (current.equals(observed)) return;
        observed = current;
        try {
            publisher.publishEvent(new RefreshRoutesEvent(this));
        } catch (RuntimeException failure) {
            observed = null;
            throw failure;
        }
    }

    @EventListener
    public void onRefreshResult(RefreshRoutesResultEvent result) {
        if (!result.isSuccess()) observed = null;
    }
}
