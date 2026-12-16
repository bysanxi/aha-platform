package com.kitaha.platform.gateway.configuration.rule;

import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.platform.gateway.rest.domain.BlacklistRule;
import com.kitaha.platform.gateway.rest.domain.LimitRule;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Component
public class LimitHelper extends GatewayRule<LimitRule> {
    // Each rule and scope owns one 60-second window, starting at the first matching request.
    private static final DefaultRedisScript<Long> COUNT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            return count
            """, Long.class);
    private final BlacklistHelper blacklist;

    public LimitHelper(StringRedisTemplate redis, BlacklistHelper blacklist) {
        super(redis, "gateway:rule:limit", "gateway:rule:limit:visits", LimitRule.class);
        this.blacklist = blacklist;
    }

    @Override
    public void saveOrUpdate(LimitRule rule) {
        if (rule.getTotal() == null || rule.getTotal() < 1 || rule.getTotal() > 9999999
                || rule.getRange() == null || (rule.getRange() != 0 && rule.getRange() != 1)) {
            throw CheckedException.badRequest("请选择计数范围并填写 1 至 9999999 的请求阈值");
        }
        super.saveOrUpdate(rule);
    }

    public boolean hostTrace(ServerWebExchange exchange) {
        var request = exchange.getRequest();
        var peer = request.getRemoteAddress();
        var now = Instant.now();
        boolean exceeded = false;
        for (var rule : rules()) {
            if (!matches(rule, request, now)) continue;
            boolean global = Integer.valueOf(0).equals(rule.getRange());
            if (!global && (peer == null || peer.getAddress() == null)) return true;
            String scope = global ? "global" : peer.getAddress().getHostAddress();
            String key = "gateway:limit:window:" + rule.getId() + ":" + scope;
            long count = redis.execute(COUNT, List.of(key));
            hit(rule.getId());
            if (count <= rule.getTotal()) continue;
            exceeded = true;
            if (count == rule.getTotal() + 1 && Boolean.TRUE.equals(rule.getBlacklist())
                    && peer != null && peer.getAddress() != null) {
                var ban = new BlacklistRule();
                ban.setIp(peer.getAddress().getHostAddress());
                ban.setDescription("触发限流，限制访问 1 小时");
                ban.setStatus(true);
                ban.setStartTime(now);
                ban.setEndTime(now.plus(1, ChronoUnit.HOURS));
                ban.setMethod(rule.getMethod());
                ban.setPath(rule.getPath());
                blacklist.saveOrUpdate(ban);
            }
        }
        return exceeded;
    }
}
