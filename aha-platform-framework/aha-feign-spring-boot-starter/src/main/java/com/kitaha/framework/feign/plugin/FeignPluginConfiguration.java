package com.kitaha.framework.feign.plugin;

import com.kitaha.framework.feign.plugin.decoder.FeignResponseDecoder;
import com.kitaha.framework.feign.plugin.mock.FeignPluginInterceptor;
import com.kitaha.framework.feign.plugin.mock.MockLoadBalancerFeignClient;
import com.kitaha.framework.feign.plugin.mock.MockProperties;
import feign.Client;
import feign.Logger;
import feign.codec.Decoder;
import feign.codec.ErrorDecoder;
import feign.optionals.OptionalDecoder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.converter.autoconfigure.ClientHttpMessageConvertersCustomizer;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.*;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
import org.springframework.cloud.openfeign.loadbalancer.LoadBalancerFeignRequestTransformer;
import org.springframework.cloud.openfeign.support.FeignHttpMessageConverters;
import org.springframework.cloud.openfeign.support.HttpMessageConverterCustomizer;
import org.springframework.cloud.openfeign.support.ResponseEntityDecoder;
import org.springframework.cloud.openfeign.support.SpringDecoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.Order;
import org.springframework.web.client.RestTemplate;

import java.util.List;

@Slf4j
@Configuration
@EnableConfigurationProperties(value = { FeignPluginProperties.class, MockProperties.class })
public class FeignPluginConfiguration {

    @Bean
    public Logger.Level feignLoggerLevel(FeignPluginProperties properties) {
        log.info("=============================== Feign Full Logger =============================== ");
        return properties.getLevel() != null ? properties.getLevel() : Logger.Level.BASIC;
    }

    @Bean
    public LoadBalancerLifecycle<Object, Object, ServiceInstance> logIpWhenError() {
        return new LoadBalancerLifecycle<>() {

            @Override
            public void onStart(Request<Object> request) {
                // 请求开始前，暂时不需要做啥
                log.debug("request => {}", request);
            }

            @Override
            public void onStartRequest(Request<Object> request, Response<ServiceInstance> lbResponse) {
                // 选完 IP，发起请求前。如果想看这次选了谁，也可以在这里打日志
                ServiceInstance instance = lbResponse.getServer();
                log.debug("instance => {}", instance);
            }

            @Override
            public void onComplete(CompletionContext<Object, ServiceInstance, Object> completionContext) {
                ServiceInstance instance = completionContext.getLoadBalancerResponse().getServer();
                if (instance == null) {
                    return;
                }
                if (completionContext.status() == CompletionContext.Status.FAILED) {
                    Throwable error = completionContext.getThrowable();
                    log.error("LoadBalancer调用失败 - 目标服务: {} , 地址: {}:{} - 异常信息: {}", instance.getServiceId(),
                            instance.getHost(), instance.getPort(),
                            error != null ? error.getMessage() : "未知错误", error);
                } else {
                    log.debug("LoadBalancer调用成功 - 目标服务: {} , 地址: {}:{}", instance.getServiceId(), instance.getHost(),
                            instance.getPort());
                }
            }
        };
    }

    @Bean
    @Primary
    @LoadBalanced
    public RestTemplate lbRestTemplate() {
        return new RestTemplate();
    }

    @Bean
    @ConditionalOnMissingBean
    public FeignHttpMessageConverters feignHttpMessageConverters(
            ObjectProvider<ClientHttpMessageConvertersCustomizer> customizers,
            ObjectProvider<HttpMessageConverterCustomizer> cloudCustomizers) {
        // The platform decoder lives in the parent context, outside the named Feign client contexts.
        return new FeignHttpMessageConverters(customizers, cloudCustomizers);
    }

    @Bean
    public Decoder feignDecoder(ObjectProvider<FeignHttpMessageConverters> messageConverters) {
        return new OptionalDecoder(new ResponseEntityDecoder(
                new FeignResponseDecoder(new SpringDecoder(messageConverters))));
    }

    @Bean
    public ErrorDecoder errorDecoder() {
        return (s, response) -> {
            log.warn("response status is:{}", response.status());
            return new ErrorDecoder.Default().decode(s, response);
        };
    }

    @Bean
    @Primary
    @ConditionalOnProperty(prefix = MockProperties.MOCK_PREFIX, name = "enabled", havingValue = "true")
    public Client feignClient(LoadBalancerClient loadBalancerClient,
            LoadBalancerClientFactory loadBalancerClientFactory,
            List<LoadBalancerFeignRequestTransformer> transformers,
            MockProperties mockProperties) {
        return new MockLoadBalancerFeignClient(new Client.Default(null, null),
                loadBalancerClient, loadBalancerClientFactory, transformers, mockProperties);
    }

    @Bean
    @Order(-999999)
    public FeignPluginInterceptor feignPluginInterceptor(FeignPluginProperties properties) {
        return new FeignPluginInterceptor(properties);
    }
}
