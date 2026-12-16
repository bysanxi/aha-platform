package com.kitaha.platform.gateway.configuration.rule;

import com.google.common.net.InetAddresses;
import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.platform.gateway.rest.domain.BlacklistRule;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import java.net.InetAddress;
import java.time.Instant;

@Component
public class BlacklistHelper extends GatewayRule<BlacklistRule> {
    public BlacklistHelper(StringRedisTemplate redis) {
        super(redis, "gateway:rule:blacklist", "gateway:blacklist:visits", BlacklistRule.class);
    }

    @Override
    public void saveOrUpdate(BlacklistRule rule) {
        if (rule.getIp() == null || !InetAddresses.isInetAddress(rule.getIp())) {
            throw CheckedException.badRequest("请填写有效的 IPv4 或 IPv6 地址");
        }
        super.saveOrUpdate(rule);
    }

    static boolean sameSource(String ip, InetAddress peer) {
        return ip != null && InetAddresses.isInetAddress(ip) && InetAddresses.forString(ip).equals(peer);
    }

    public boolean valid(ServerWebExchange exchange) {
        var request = exchange.getRequest();
        var address = request.getRemoteAddress();
        var now = Instant.now();
        for (var rule : rules()) {
            if (!matches(rule, request, now)) continue;
            if (address == null || address.getAddress() == null) return true;
            if (sameSource(rule.getIp(), address.getAddress())) {
                hit(rule.getId());
                return true;
            }
        }
        return false;
    }
}
