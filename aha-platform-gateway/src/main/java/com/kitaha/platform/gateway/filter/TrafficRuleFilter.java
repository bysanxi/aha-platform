package com.kitaha.platform.gateway.filter;

import com.kitaha.platform.gateway.configuration.rule.BlacklistHelper;
import com.kitaha.platform.gateway.configuration.rule.LimitHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Component
@RequiredArgsConstructor
public class TrafficRuleFilter implements GlobalFilter, Ordered {
    private final BlacklistHelper blacklist;
    private final LimitHelper limits;

    @Override
    public int getOrder() {
        return -20; // Match the public path before StripPrefix and RewritePath.
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return Mono.fromCallable(() -> blacklist.valid(exchange) ? 403 : limits.hostTrace(exchange) ? 429 : 200)
                .subscribeOn(Schedulers.boundedElastic())
                .onErrorReturn(503)
                .flatMap(code -> switch (code) {
                    case 200 -> chain.filter(exchange);
                    case 403 -> GatewayManagementAccess.reject(exchange, code, "该来源访问受限");
                    case 429 -> GatewayManagementAccess.reject(exchange, code, "已超过限流阈值");
                    default -> GatewayManagementAccess.reject(exchange, 503, "网关规则暂不可用");
                });
    }
}
