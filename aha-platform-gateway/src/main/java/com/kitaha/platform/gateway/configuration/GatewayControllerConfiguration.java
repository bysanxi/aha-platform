package com.kitaha.platform.gateway.configuration;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.VirtualThreadTaskExecutor;
import org.springframework.web.reactive.config.BlockingExecutionConfigurer;
import org.springframework.web.reactive.config.WebFluxConfigurer;

@Configuration
public class GatewayControllerConfiguration implements WebFluxConfigurer {
    @Override
    public void configureBlockingExecution(BlockingExecutionConfigurer configurer) {
        // Management controllers use blocking discovery and Redis clients.
        configurer.setExecutor(new VirtualThreadTaskExecutor("gateway-admin-"))
                .setControllerMethodPredicate(method -> method.getBeanType().getPackageName()
                        .equals("com.kitaha.platform.gateway.rest"));
    }
}
