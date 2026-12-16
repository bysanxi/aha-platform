package com.kitaha.platform.gateway.filter;

import com.kitaha.framework.commons.FeignConstants;
import com.kitaha.framework.commons.JacksonUtils;
import com.kitaha.framework.commons.entity.Result;
import org.springframework.cloud.client.loadbalancer.reactive.LoadBalancedExchangeFilterFunction;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Management controllers are handled by WebFlux itself, outside the Gateway GlobalFilter chain. */
@Component
public class GatewayManagementAccess implements WebFilter {
    private static final Map<PathPattern, String> SCOPES = Map.of(
            pattern("/rules/routes"), "route", pattern("/discoveries"), "route",
            pattern("/rules/limits"), "limit", pattern("/rules/blacklist"), "blacklist");
    private static final ParameterizedTypeReference<Result<List<String>>> PERMISSIONS = new ParameterizedTypeReference<>() {};
    private final WebClient iam;

    public GatewayManagementAccess(LoadBalancedExchangeFilterFunction loadBalancer) {
        this.iam = WebClient.builder().filter(loadBalancer::filter).build();
    }

    private static PathPattern pattern(String path) {
        return PathPatternParser.defaultInstance.parse("/gateway" + path + "/**");
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var request = exchange.getRequest();
        var path = request.getPath().pathWithinApplication();
        var scope = SCOPES.entrySet().stream().filter(entry -> entry.getKey().matches(path)).findFirst();
        if (scope.isEmpty()) return chain.filter(exchange);
        var headers = request.getHeaders().get(HttpHeaders.AUTHORIZATION);
        if (headers == null || headers.size() != 1 || !headers.getFirst().matches("(?i)Bearer [^\\s,]+")) {
            return reject(exchange, 401, "请先登录");
        }
        String permission = "dev:gateway:" + scope.get().getValue();
        boolean read = HttpMethod.GET.equals(request.getMethod()) || HttpMethod.HEAD.equals(request.getMethod());
        return iam.get().uri("http://" + FeignConstants.AUTH_FEIGN_NAME + "/token/func_permissions")
                .header(HttpHeaders.AUTHORIZATION, headers.getFirst())
                .exchangeToMono(response -> {
                    int status = response.statusCode().value();
                    if (status == 401 || status == 403) return Mono.just(status);
                    if (status != 200) return Mono.just(503);
                    return response.bodyToMono(PERMISSIONS).map(result -> {
                        int code = result.getCode();
                        if (code == 401 || code == 403) return code;
                        if (code != 200 || result.getData() == null) return 503;
                        var codes = result.getData();
                        return codes.contains(permission) && (read || codes.contains(permission + ":write")) ? 200 : 403;
                    });
                }).timeout(Duration.ofSeconds(4)).defaultIfEmpty(503)
                .doOnError(error -> org.slf4j.LoggerFactory.getLogger(GatewayManagementAccess.class)
                        .warn("IAM permission lookup failed: {}", error.getClass().getSimpleName()))
                .onErrorReturn(503)
                .flatMap(code -> switch (code) {
                    case 200 -> {
                        var headersOut = exchange.getResponse().getHeaders();
                        headersOut.setCacheControl("no-store");
                        headersOut.set("X-Aha-Gateway-Management", "1");
                        yield chain.filter(exchange);
                    }
                    case 401 -> reject(exchange, code, "登录已失效");
                    case 403 -> reject(exchange, code, "无权管理该网关规则");
                    default -> reject(exchange, 503, "暂时无法核验操作权限");
                });
    }

    static Mono<Void> reject(ServerWebExchange exchange, int code, String message) {
        var response = exchange.getResponse();
        response.setStatusCode(org.springframework.http.HttpStatusCode.valueOf(code));
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().setCacheControl("no-store");
        return response.writeWith(Mono.just(response.bufferFactory().wrap(JacksonUtils.toJsonBytes(Result.fail(code, message)))));
    }
}
