package com.kitaha.platform.iam.contract.account;

import cn.hutool.core.lang.RegexPool;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** 账户查询、注册、密码重置和短信登录，沿用各自的用户及令牌路径。 */
public interface UserAccountApi {
    enum LookupType { username, email, mobile }

    record Lookup(@NotBlank String tenantCode, @NotNull LookupType type,
                  @NotBlank @Size(max = 255) String value) {}
    record Account(Long id, String username, Boolean status) {}
    record Registration(@NotBlank String tenantCode, @Email @Size(max = 255) String email,
                        @Size(max = 11) @Pattern(regexp = RegexPool.MOBILE) String mobile,
                        @Pattern(regexp = PasswordPolicy.PATTERN) String password) {}
    record Registered(Long userId) {}
    record PasswordReset(@NotBlank String tenantCode, @NotBlank @Pattern(regexp = PasswordPolicy.PATTERN) String newPassword) {}
    record MobileLogin(@NotBlank String tenantCode, @NotBlank @Size(max = 11) @Pattern(regexp = RegexPool.MOBILE) String mobile,
                       WebLoginProof webLogin) {}

    @PostMapping("/users/lookup")
    Account lookup(@Valid @RequestBody Lookup request);

    @PostMapping("/users/register")
    Registered register(@Valid @RequestBody Registration request);

    @PostMapping("/users/{userId}/password-reset")
    Registered resetPassword(@PathVariable("userId") Long userId, @Valid @RequestBody PasswordReset request);

    @PostMapping("/token/mobile-login")
    LoginResp mobileLogin(@Valid @RequestBody MobileLogin request);
}
