package com.kitaha.platform.gateway.configuration.rule;

import cn.hutool.core.util.IdUtil;
import com.kitaha.framework.commons.JacksonUtils;
import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.platform.gateway.rest.domain.CommonRule;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.util.AntPathMatcher;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public abstract class GatewayRule<T extends CommonRule> {
    private static final AntPathMatcher PATHS = new AntPathMatcher();
    private static final Set<String> METHODS = Set.of("ALL","GET","POST","DELETE","PUT","PATCH","HEAD","OPTIONS");
    protected final StringRedisTemplate redis;
    private final String key;
    private final String visits;
    private final Class<T> type;

    protected GatewayRule(StringRedisTemplate redis, String key, String visits, Class<T> type) {
        this.redis = redis;
        this.key = key;
        this.visits = visits;
        this.type = type;
    }

    static boolean matches(CommonRule rule, ServerHttpRequest request, Instant now) {
        if (!Boolean.TRUE.equals(rule.getStatus()) || rule.getPath() == null) return false;
        if (rule.getStartTime() != null && now.isBefore(rule.getStartTime())) return false;
        if (rule.getEndTime() != null && !now.isBefore(rule.getEndTime())) return false;
        return ("ALL".equals(rule.getMethod()) || request.getMethod().matches(rule.getMethod()))
                && PATHS.match(rule.getPath(), request.getURI().getPath());
    }

    protected List<T> rules() {
        return redis.<String, String>opsForHash().values(key).stream()
                .map(json -> JacksonUtils.toBean(json, type)).toList();
    }

    protected void hit(String id) {
        redis.opsForHash().increment(visits, id, 1);
    }

    public List<T> query() {
        var counts = redis.<String, String>opsForHash().entries(visits);
        var rules = rules().stream().sorted(Comparator.comparing(CommonRule::getId)).toList();
        rules.forEach(rule -> rule.setVisits(Long.parseLong(counts.getOrDefault(rule.getId(), "0"))));
        return rules;
    }

    public void saveOrUpdate(T rule) {
        if (rule.getStatus() == null || rule.getMethod() == null || !METHODS.contains(rule.getMethod())
                || rule.getPath() == null || !rule.getPath().matches("/[a-zA-Z0-9_./*?~-]{1,254}")) {
            throw CheckedException.badRequest("请检查方法、状态和以 / 开头的请求路径");
        }
        if (rule.getStartTime() != null && rule.getEndTime() != null && !rule.getEndTime().isAfter(rule.getStartTime())) {
            throw CheckedException.badRequest("结束时间须晚于开始时间");
        }
        if (rule.getId() == null) {
            rule.setId(IdUtil.fastSimpleUUID());
            rule.setCreateTime(Instant.now());
        } else {
            String old = redis.<String,String>opsForHash().get(key, rule.getId());
            if (old == null) throw CheckedException.notFound("规则不存在，请刷新");
            rule.setCreateTime(JacksonUtils.toBean(old, type).getCreateTime());
        }
        rule.setVisits(null);
        redis.opsForHash().put(key, rule.getId(), JacksonUtils.toJson(rule));
    }

    public void delete(String id) {
        redis.opsForHash().delete(key, id);
        redis.opsForHash().delete(visits, id);
    }

    public interface Constants {
        String GATEWAY_RULE_ROUTE = "gateway:rule:route";
    }
}
