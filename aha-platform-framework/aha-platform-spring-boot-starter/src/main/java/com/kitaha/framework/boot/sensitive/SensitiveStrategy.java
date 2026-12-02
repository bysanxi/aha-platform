package com.kitaha.framework.boot.sensitive;

public interface SensitiveStrategy {

    /**
     * 脱敏策略
     *
     * @param original original
     * @return 脱敏后的值
     */
    default String serialize(String original) {
        return original;
    }

}
