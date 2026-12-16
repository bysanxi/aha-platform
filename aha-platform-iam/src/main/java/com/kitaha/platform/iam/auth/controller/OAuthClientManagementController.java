package com.kitaha.platform.iam.auth.controller;

import cn.dev33.satoken.same.SaSameUtil;
import com.kitaha.framework.commons.entity.Result;
import com.kitaha.platform.iam.auth.service.OAuthClientRegistry;
import com.kitaha.platform.iam.contract.oauth.OAuthClientApi;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class OAuthClientManagementController implements OAuthClientApi {
    private final OAuthClientRegistry registry;

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<?>> invalidBody() {
        return ResponseEntity.badRequest().body(Result.fail(400, "无效的客户端管理请求"));
    }

    @Override
    public Client register(Registration registration) {
        SaSameUtil.checkCurrentRequestToken();
        return registry.register(registration);
    }

    @Override
    public Client find(String clientId) {
        SaSameUtil.checkCurrentRequestToken();
        return registry.find(clientId);
    }

    @Override
    public Client bind(String clientId, Binding binding) {
        SaSameUtil.checkCurrentRequestToken();
        return registry.bind(clientId, binding);
    }

    @Override
    public Client disable(String clientId) {
        SaSameUtil.checkCurrentRequestToken();
        return registry.disable(clientId);
    }

    @Override
    public Client revoke(String clientId) {
        SaSameUtil.checkCurrentRequestToken();
        return registry.revoke(clientId);
    }

    @Override
    public Client rotate(String clientId, NewSecret secret) {
        SaSameUtil.checkCurrentRequestToken();
        return registry.rotate(clientId, secret.clientSecret());
    }
}
