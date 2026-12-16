package com.kitaha.framework.security.configuration;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.SameTokenInvalidException;
import cn.dev33.satoken.exception.SaTokenException;
import com.kitaha.framework.commons.entity.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理
 */
@Slf4j
@Order(-100)
@RestControllerAdvice
public class OAuth2ExceptionHandler {

    @ExceptionHandler(NotLoginException.class)
    public ResponseEntity<Result<?>> handlerException(NotLoginException e) {
        // Sa-Token can include the rejected bearer credential in the exception message.
        log.warn("Login rejected, reason type={}", e.getType());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Result.fail(HttpStatus.UNAUTHORIZED.value(), "登录会话失效,请重新登录"));
    }

    @ExceptionHandler(SaTokenException.class)
    public ResponseEntity<Result<?>> handlerException(SaTokenException e) {
        SaTokenContext context = SaHolder.getContext();
        if (context != null && context.isValid()) {
            log.warn("Authorization rejected, code={}", e.getCode());
        }
        String message = e instanceof SameTokenInvalidException ? "无效的 Same-Token" : e.getMessage();
        return ResponseEntity.ok(Result.fail(HttpStatus.FORBIDDEN.value(), message));
    }
}
