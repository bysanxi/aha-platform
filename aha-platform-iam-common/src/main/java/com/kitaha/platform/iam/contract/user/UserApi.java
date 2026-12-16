package com.kitaha.platform.iam.contract.user;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;
import java.util.Set;

/** 查询当前调用方可见的用户。 */
public interface UserApi {
    String PATH = "/users";

    @Operation(summary = "用户信息查询")
    @GetMapping("/{id}")
    UserInfoResp findById(@PathVariable("id") Long id);

    @Operation(summary = "ID批量查询")
    @PostMapping("/batch_ids")
    Map<Long, UserInfoResp> findByIds(@RequestBody Set<Long> ids);

    @Operation(summary = "用户列表 - [Levin] - [DONE]")
    @PostMapping("/page")
    UserPage pageList(@RequestBody UserPageReq req);
}
