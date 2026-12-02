package com.kitaha.framework.commons.exception;

import com.kitaha.framework.commons.entity.Dict;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.text.MessageFormat;

/**
 * 检查型异常
 *
 * @since 2019-03-13
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CheckedException extends RuntimeException {
    
    private static final int BAD_REQUEST = 400;
    private static final int FORBIDDEN = 403;
    private static final int NOT_FOUND = 404;
    
    /**
     * 规范的HTTP状态响应码,如400/403/503等
     */
    private transient int code;
    private transient Object[] args;
    
    public CheckedException(String message) {
        super(message);
        this.setCode(BAD_REQUEST);
    }
    
    public CheckedException(String message, Throwable e) {
        super(message, e);
        this.setCode(BAD_REQUEST);
    }
    
    public CheckedException(int code, String message, Object... arguments) {
        super(message);
        this.setCode(code);
        this.setArgs(arguments);
    }
    
    public CheckedException(int code, String message, Object[] arguments, Throwable t) {
        super(message, t);
        this.code = code;
        this.args = arguments;
    }
    
    /**
     * badRequest
     *
     * @param message 错误消息
     * @return 异常
     */
    public static CheckedException badRequest(String message) {
        return new CheckedException(BAD_REQUEST, message);
    }
    
    /**
     * badRequest 支持参数占位符（badRequest(订单 {0} 不存在,AP1001) 会被编译成 订单 AP1001 不存在）
     *
     * @param message   错误消息
     * @param arguments arguments
     * @return 异常
     */
    public static CheckedException badRequest(String message, Object... arguments) {
        return new CheckedException(BAD_REQUEST, MessageFormat.format(message, arguments), arguments);
    }
    
    public static CheckedException badRequest(int code, String message) {
        return new CheckedException(code, message);
    }
    
    /**
     * badRequest
     *
     * @param dict 实现了 Dict 接口的任何类，意味着是可插拔的
     * @return 异常
     */
    public static CheckedException badRequest(Dict<Integer> dict) {
        return new CheckedException(dict.getValue(), dict.getLabel());
    }
    
    public static CheckedException badRequest(int code, String message, String arg) {
        return new CheckedException(code, String.format(message, arg));
    }
    
    public static CheckedException notFound(String message, Object... arguments) {
        return new CheckedException(NOT_FOUND, MessageFormat.format(message, arguments), arguments);
    }
    
    public static CheckedException notFound(int code, String message, String arg) {
        return new CheckedException(code, String.format(message, arg));
    }
    
    public static CheckedException notFound(String message) {
        return new CheckedException(NOT_FOUND, message);
    }
    
    public static CheckedException notFound(int code, String message) {
        return new CheckedException(code, message);
    }
    
    public static CheckedException forbidden() {
        return forbidden("登录过期,请重新登录");
    }
    
    public static CheckedException forbidden(String message) {
        return new CheckedException(FORBIDDEN, "登录过期,请重新登录");
    }
    
}
