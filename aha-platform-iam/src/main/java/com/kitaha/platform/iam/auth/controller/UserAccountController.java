package com.kitaha.platform.iam.auth.controller;

import cn.dev33.satoken.same.SaSameUtil;
import com.kitaha.platform.iam.auth.service.UserAccountService;
import com.kitaha.platform.iam.contract.account.LoginResp;
import com.kitaha.platform.iam.contract.account.UserAccountApi;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class UserAccountController implements UserAccountApi {
    private final UserAccountService accounts;

    @Override
    public Account lookup(Lookup request) {
        SaSameUtil.checkCurrentRequestToken();
        return accounts.lookup(request);
    }

    @Override
    public Registered register(Registration request) {
        SaSameUtil.checkCurrentRequestToken();
        return accounts.register(request);
    }

    @Override
    public Registered resetPassword(Long userId, PasswordReset request) {
        SaSameUtil.checkCurrentRequestToken();
        return accounts.resetPassword(userId, request);
    }

    @Override
    public LoginResp mobileLogin(MobileLogin request) {
        SaSameUtil.checkCurrentRequestToken();
        return accounts.mobileLogin(request);
    }
}
