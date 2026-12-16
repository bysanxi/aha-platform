package com.kitaha.platform.gateway.configuration.rule;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.core.util.URLUtil;
import org.springframework.cloud.gateway.config.GatewayProperties;
import com.kitaha.framework.commons.JacksonUtils;
import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.platform.gateway.rest.domain.RouteRule;
import com.kitaha.platform.gateway.route.RedisRouteDynamicGatewayService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.cloud.gateway.filter.FilterDefinition;
import org.springframework.cloud.gateway.handler.predicate.PredicateDefinition;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static com.kitaha.platform.gateway.configuration.rule.GatewayRule.Constants.GATEWAY_RULE_ROUTE;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;

/**
 * @see org.springframework.cloud.gateway.actuate.GatewayControllerEndpoint
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "spring.cloud.gateway.dynamic-route", name = "type", havingValue = "redis", matchIfMissing = true)
public class RouteRuleHelper {

    private final GatewayProperties properties;
    private final StringRedisTemplate stringRedisTemplate;
    private final RedisRouteDynamicGatewayService redisRouteDynamicGatewayService;
    private final DiscoveryClient discoveryClient;
    
    public void saveOrUpdate(RouteRule rule) {
        if (rule == null) {
            throw CheckedException.notFound("rule 不能为空");
        }
        checkMutable(rule.getId());
        validate(rule);
        Object previous = stringRedisTemplate.opsForHash().get(GATEWAY_RULE_ROUTE, rule.getId());
        rule.setCreateTime(previous == null ? Instant.now() : JacksonUtils.toBean(previous.toString(), RouteRule.class).getCreateTime());
        if (published(rule.getId())) throw CheckedException.badRequest("请先下线再编辑路由");
        rule.setDynamic(true);
        rule.setRegistered(null);
        rule.setStatus(false);
        stringRedisTemplate.opsForHash().put(GATEWAY_RULE_ROUTE, rule.getId(), JacksonUtils.toJson(rule));
    }

    private boolean published(String id) {
        return Boolean.TRUE.equals(stringRedisTemplate.opsForHash().hasKey("gateway_dynamic_route", id));
    }

    private void checkMutable(String id) {
        if (id == null || !id.matches("[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,99}") || id.startsWith("CompositeDiscoveryClient_")
                || properties.getRoutes().stream().anyMatch(route -> id.equals(route.getId()))) {
            throw CheckedException.badRequest("初始路由只读，或路由 ID 无效");
        }
    }

    static void validate(RouteRule rule) {
        if (rule.getName() == null || !rule.getName().matches("[a-zA-Z0-9][a-zA-Z0-9.-]{0,126}")
                || !("lb://" + rule.getName()).equals(rule.getUri()) || rule.getOrder() == null) {
            throw CheckedException.badRequest("请填写注册服务名、对应的 lb:// 地址和顺序");
        }
        if (rule.getPredicates() == null || rule.getPredicates().size() != 1) {
            throw CheckedException.badRequest("需要一个 Path 条件");
        }
        var predicate = rule.getPredicates().getFirst();
        if (predicate == null || !"Path".equals(predicate.getName()) || CollectionUtil.isEmpty(predicate.getArgs())) {
            throw CheckedException.badRequest("请选择 Path 并填写路径");
        }
        for (String path : predicate.getArgs()) {
            if (path == null || !path.matches("/[a-zA-Z0-9_-]+(?:/[a-zA-Z0-9_.-]+)*(?:/\\*\\*)?/?")
                    || path.contains("..") || path.matches("/(?:iam|gateway|actuator)(?:/.*)?")) {
                throw CheckedException.badRequest("请使用独立业务路径，可用 /** 结尾，保留路径不可修改");
            }
        }
        if (rule.getFilters() == null) return;
        if (rule.getFilters().size() > 1) throw CheckedException.badRequest("最多配置一个 StripPrefix");
        for (var filter : rule.getFilters()) {
            if (filter == null || !"StripPrefix".equals(filter.getName()) || filter.getArgs() == null
                    || filter.getArgs().size() != 1 || filter.getArgs().getFirst() == null
                    || !"parts".equals(filter.getArgs().getFirst().getKey())
                    || !String.valueOf(filter.getArgs().getFirst().getValue()).matches("[1-9][0-9]?")) {
                throw CheckedException.badRequest("仅支持 StripPrefix，parts 为 1 至 99");
            }
        }
    }
    
    private boolean publish(RouteRule rule) {
        validate(rule);
        final List<String> services = discoveryClient.getServices();
        RouteDefinition routeDefinition = new RouteDefinition();
        routeDefinition.setId(rule.getId());
        routeDefinition.setOrder(rule.getOrder());
        routeDefinition.setUri(URLUtil.toURI(rule.getUri()));
        if (CollectionUtil.isNotEmpty(rule.getPredicates())) {
            final List<PredicateDefinition> predicates = rule.getPredicates().stream().map(predicate -> {
                return new PredicateDefinition(predicate.getName() + "=" + String.join(",", predicate.getArgs()));
            }).collect(toList());
            routeDefinition.setPredicates(predicates);
        }
        if (CollectionUtil.isNotEmpty(rule.getFilters())) {
            List<FilterDefinition> filters = rule.getFilters().stream().map(filter -> {
                FilterDefinition definition = new FilterDefinition();
                final Map<String, String> args = filter.getArgs().stream()
                        .collect(toMap(RouteRule.Filter.FilterArg::getKey, RouteRule.Filter.FilterArg::getValue));
                definition.setArgs(args);
                definition.setName(filter.getName());
                return definition;
            }).collect(toList());
            routeDefinition.setFilters(filters);
        }
        if (services.contains(rule.getName())) {
            rule.setStatus(true);
            redisRouteDynamicGatewayService.saveOrUpdate(routeDefinition);
            stringRedisTemplate.opsForHash().put(GATEWAY_RULE_ROUTE, rule.getId(), JacksonUtils.toJson(rule));
            return true;
        }
        return false;
    }
    
    /**
     * @param id     路由ID
     * @param status true = 上线 false = 下线
     */
    public void routeHandler(String id, Boolean status) {
        checkMutable(id);
        final Object object = stringRedisTemplate.opsForHash().get(GATEWAY_RULE_ROUTE, id);
        if (object == null) {
            throw CheckedException.notFound("路由不存在");
        }
        RouteRule rule = JacksonUtils.toBean(object.toString(), RouteRule.class);
        if (status) {
            final boolean publish = publish(rule);
            if (!publish) {
                throw CheckedException.badRequest("发布失败,服务未注册");
            }
        } else {
            rule.setStatus(false);
            stringRedisTemplate.opsForHash().put(GATEWAY_RULE_ROUTE, rule.getId(), JacksonUtils.toJson(rule));
            redisRouteDynamicGatewayService.delete(id);
        }
    }
    
    public List<RouteRule> query() {
        var routeDefinitions = properties.getRoutes();
        var publishedIds = stringRedisTemplate.opsForHash().keys("gateway_dynamic_route");
        final List<String> services = discoveryClient.getServices();
        // Service discovery can be incomplete on a single replica. A GET must never unpublish a route.
        List<RouteRule> routeRules = stringRedisTemplate.<String, String>opsForHash().entries(GATEWAY_RULE_ROUTE)
                .values().stream().map(json -> {
                    RouteRule rule = JacksonUtils.toBean(json, RouteRule.class);
                    rule.setStatus(publishedIds.contains(rule.getId()));
                    rule.setRegistered(services.contains(rule.getName()));
                    rule.setDynamic(true);
                    return rule;
                }).collect(toList());
        final List<String> idList = routeRules.stream().map(RouteRule::getId).toList();
        for (RouteDefinition routeDefinition : routeDefinitions) {
            if (idList.contains(routeDefinition.getId()) || StringUtils.contains(routeDefinition.getId(), "CompositeDiscoveryClient_")) {
                continue;
            }
            RouteRule rule = new RouteRule();
            rule.setId(routeDefinition.getId());
            rule.setStatus(true);
            rule.setUri(routeDefinition.getUri().toString());
            rule.setOrder(routeDefinition.getOrder());
            rule.setName(StrUtil.blankToDefault(routeDefinition.getUri().getHost(), rule.getUri().replace("lb:ws://", "").replace("lb:wss://", "")));
            rule.setDynamic(false);
            rule.setPredicates(routeDefinition.getPredicates().stream()
                    .filter(predicate -> "Path".equals(predicate.getName())).map(predicate -> {
                        var path = new RouteRule.Predicate();
                        path.setName("Path");
                        path.setArgs(List.copyOf(predicate.getArgs().values()));
                        return path;
                    }).toList());
            final List<RouteRule.Filter> filters = routeDefinition.getFilters().stream().map(filterDefinition -> {
                if (!"StripPrefix".equals(filterDefinition.getName())) {
                    return RouteRule.Filter.builder().name(filterDefinition.getName()).args(List.of()).build();
                }
                List<RouteRule.Filter.FilterArg> args = filterDefinition.getArgs().entrySet().stream().map(entry -> RouteRule.Filter.FilterArg.builder()
                        .key(entry.getKey()).value(entry.getValue()).build()).collect(toList());
                return RouteRule.Filter.builder().args(args).name(filterDefinition.getName()).build();
            }).collect(toList());
            rule.setFilters(filters);
            routeRules.add(rule);
        }
        return routeRules;
    }
    
    public void delete(String id) {
        checkMutable(id);
        if (published(id)) throw CheckedException.badRequest("请先下线路由");
        stringRedisTemplate.opsForHash().delete(GATEWAY_RULE_ROUTE, id);
    }
}
