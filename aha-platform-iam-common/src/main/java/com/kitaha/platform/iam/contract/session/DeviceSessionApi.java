package com.kitaha.platform.iam.contract.session;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** 设备会话内部接口。受信身份由业务服务核验浏览器授权后提供。 */
public interface DeviceSessionApi {
    String PATH = "/internal/device-sessions";

    record Challenge(String nonce, long expiresIn) {
        @Override public String toString() { return "[device challenge]"; }
    }

    record Authorization(long tenantId, long userId, String clientId, String installationJkt,
                         String authorizationDigest, String browserDigest, String operationId) {
        @Override public String toString() { return "[device authorization]"; }
    }

    record Request(Authorization authorization, String sessionRef, String stagedDigest, String proof) {
        @Override public String toString() { return "[device request]"; }
    }

    record Reply(String state, String sessionRef, String accessToken, String refreshToken,
                 String encryptedRefresh, Long sequence, Long expiresIn) {
        @Override public String toString() { return "[device reply]"; }
    }

    @PostMapping("/challenge")
    Challenge challenge();

    @PostMapping("/prepare")
    Reply prepare(@RequestBody Request request);

    @PostMapping("/commit")
    Reply commit(@RequestBody Request request);

    @PostMapping("/status")
    Reply status(@RequestBody Request request);

    @PostMapping("/cancel")
    Reply cancel(@RequestBody Request request);
}
