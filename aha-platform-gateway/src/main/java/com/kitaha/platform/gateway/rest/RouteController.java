package com.kitaha.platform.gateway.rest;

import com.kitaha.framework.commons.entity.Result;
import com.kitaha.platform.gateway.configuration.rule.RouteRuleHelper;
import com.kitaha.platform.gateway.rest.domain.RouteRule;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * http://localhost:15000/actuator/gateway/routes
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "spring.cloud.gateway.dynamic-route", name = "type", havingValue = "redis", matchIfMissing = true)
@RequestMapping("/gateway/rules/routes")
public class RouteController {
    
    private final RouteRuleHelper routeRuleHelper;
    
    @GetMapping
    public Result<Map<String, Object>> query() {
        Map<String, Object> data = new HashMap<>(5);
        final List<RouteRule> limitRules = routeRuleHelper.query();
        data.put("total", limitRules.size());
        data.put("records", limitRules);
        data.put("current", 1);
        data.put("size", 20);
        data.put("pages", 1);
        return Result.success(data);
    }
    
    @SneakyThrows
    @PostMapping
    public Result<Void> add(@Validated @RequestBody RouteRule rule) {
        routeRuleHelper.saveOrUpdate(rule);
        return Result.success();
    }
    
    @PatchMapping("/{id}/{status}")
    public Result<Void> status(@PathVariable String id, @PathVariable Boolean status) {
        this.routeRuleHelper.routeHandler(id, status);
        return Result.success();
    }
    
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        this.routeRuleHelper.delete(id);
        return Result.success();
    }
    
}
