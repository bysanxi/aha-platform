package com.kitaha.framework.security.configuration;

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

import static com.kitaha.framework.security.configuration.SecurityExtProperties.PLUGIN_PREFIX;

/**
 * 扩展安全配置
 */
@Data
@ConfigurationProperties(prefix = PLUGIN_PREFIX)
public class SecurityExtProperties implements EnvironmentAware {

    public static final String PLUGIN_PREFIX = "extend.security";

    /**
     * 默认的过滤地址
     */
    private List<String> defaultIgnoreUrls = List.of("/login", "/error", "/oauth2/**",
            "/favicon.ico", "/css/**", "/webjars/**",
            "/swagger-ui.html", "/doc.html", "/v3/api-docs/**");

    /**
     * 是否启用 oauth2 协议（不启用也不影响正常登录）
     */
    private boolean enabledOauth2;

    /**
     * 忽略资源
     */
    private Ignore ignore = new Ignore();

    /**
     * 服务端配置
     */
    private Server server = new Server();

    /** All services sharing IAM must use the same namespace, regardless of their own application name. */
    @Override
    public void setEnvironment(Environment environment) {
        String namespace = environment.getProperty("spring.cloud.nacos.discovery.namespace",
                environment.getProperty("spring.cloud.nacos.config.namespace", "public"));
        server.setDeviceSessionScope(ManagedDeviceAccess.scope(namespace, StpUtil.getLoginType()));
    }

    /**
     * 客户端配置
     */
    private Client client = new Client();
    private InnerService innerService = new InnerService();

    @Data
    public static class Server {


        /**
         * 用户信息KEY
         * %s = token
         */
        private String tokenInfoKey = "tokenInfo";

        /** Derived before configuration binding. An explicit deployment-wide override takes precedence. */
        private String deviceSessionScope;
    }

    @Data
    public static class Client {

    }

    @Data
    public static class Ignore {

        private List<String> resourceUrls = new ArrayList<>();
    }

    @Data
    public static class InnerService {

        /**
         * 白名单
         */
        private List<String> whiteLists = new ArrayList<>();

    }

}
