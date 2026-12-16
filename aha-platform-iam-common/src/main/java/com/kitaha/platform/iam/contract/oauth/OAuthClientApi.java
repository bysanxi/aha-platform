package com.kitaha.platform.iam.contract.oauth;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** OAuth 客户端内部管理接口。 */
public interface OAuthClientApi {
    String PATH = "/internal/oauth2/clients";

    record Registration(String clientId, String clientSecret, Long userId, String tenantCode) {}
    record Binding(Long userId, String tenantCode) {}
    record NewSecret(String clientSecret) {}
    record Client(String clientId, Long userId, String tenantCode, boolean enabled, long authzVersion) {}

    @PostMapping(PATH)
    Client register(@RequestBody Registration registration);

    @GetMapping(PATH + "/{clientId}")
    Client find(@PathVariable("clientId") String clientId);

    @PutMapping(PATH + "/{clientId}/binding")
    Client bind(@PathVariable("clientId") String clientId, @RequestBody Binding binding);

    @PostMapping(PATH + "/{clientId}/disable")
    Client disable(@PathVariable("clientId") String clientId);

    @PostMapping(PATH + "/{clientId}/revoke")
    Client revoke(@PathVariable("clientId") String clientId);

    @PutMapping(PATH + "/{clientId}/secret")
    Client rotate(@PathVariable("clientId") String clientId, @RequestBody NewSecret secret);
}
