package com.kitaha.framework.boot.response;

import com.google.common.collect.Lists;
import com.kitaha.framework.commons.annotation.IgnoreGlobalResponse;
import com.kitaha.framework.commons.entity.Result;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.List;

@Slf4j
@Configuration
@RestControllerAdvice(annotations = {RestController.class})
public class GlobalResponseBodyAdvice implements ResponseBodyAdvice<Object> {

    public static final String RESPONSE_DATA_REWRITE = "rewrite";
    private static final String REWRITE = "1";
    private static final List<String> IGNORE_URLS = Lists.newArrayList("/v3/api-docs", "/v3/api-docs/swagger-config");

    @SneakyThrows
    @Override
    public Object beforeBodyWrite(Object body, @NonNull MethodParameter methodParameter, @NonNull MediaType mediaType,
                                  @NonNull Class<? extends HttpMessageConverter<?>> aClass,
                                  @NonNull ServerHttpRequest serverHttpRequest, @NonNull ServerHttpResponse serverHttpResponse) {
        final IgnoreGlobalResponse methodAnnotation = methodParameter.getMethodAnnotation(IgnoreGlobalResponse.class);
        if (methodAnnotation != null) {
            log.info("忽略全局包装Result 对象,原因是 -{}", methodAnnotation.description());
            return body;
        }
        final HttpHeaders requestHeaders = serverHttpRequest.getHeaders();
        String path = serverHttpRequest.getURI().getPath();
        // 判单当前请求是否需要经过Response统一结果封装
        String isReWrite = requestHeaders.containsHeader(RESPONSE_DATA_REWRITE) ? requestHeaders.getFirst(RESPONSE_DATA_REWRITE) : REWRITE;
        serverHttpResponse.getHeaders().add(RESPONSE_DATA_REWRITE, REWRITE);
        if (IGNORE_URLS.contains(path) ||
                path.startsWith("/warm-flow/") ||
                path.startsWith("/warm-flow-ui/")) {
            return body;
        }
        if (REWRITE.equals(isReWrite) || StringUtils.isBlank(isReWrite)) {
            switch (body) {
                case null -> {
                    return Result.success();
                }
                case Result<?> ignored -> {
                    return body;
                }
                case Byte[] ignored -> {
                    return body;
                }
                case String ignored -> {
                    serverHttpResponse.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    return Result.success(body).toString();
                }
                default -> {
                }
            }
            return Result.success(body);
        } else {
            return body;
        }
    }

    @Override
    public boolean supports(@NonNull MethodParameter methodParameter, @NonNull Class<? extends HttpMessageConverter<?>> aClass) {
        return true;
    }
}