package com.kitaha.platform.iam.auth.session;

import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.dao.SaTokenDao;
import com.kitaha.framework.security.configuration.SecurityExtProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

class LoginCapacityTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withInitializer(ctx -> {
                var env = ctx.getEnvironment();
                try {
                    new YamlPropertySourceLoader().load("iam", new ClassPathResource("security.yaml"))
                            .forEach(env.getPropertySources()::addLast);
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
                var config = Binder.get(env).bind("sa-token", SaTokenConfig.class).get();
                ctx.getBeanFactory().registerSingleton("tokenConfig", config);
            })
            .withBean(SecurityExtProperties.class)
            .withBean(SaTokenDao.class, () -> mock(SaTokenDao.class, withSettings().mockMaker("mock-maker-proxy")))
            .withBean(SessionLifecycle.class);

    @Test
    void packagedPolicyIsUnlimitedWithoutTokenSharing() {
        context.run(ctx -> {
            var config = ctx.getBean(SaTokenConfig.class);
            assertThat(config.getMaxLoginCount()).isEqualTo(-1);
            assertThat(config.getIsConcurrent()).isTrue();
            assertThat(config.getIsShare()).isFalse();
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 1, 5})
    void acceptsExplicitPolicy(int maximum) {
        context.withPropertyValues("sa-token.max-login-count=" + maximum).run(ctx ->
                assertThat(ctx.getBean(SaTokenConfig.class).getMaxLoginCount()).isEqualTo(maximum));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -2})
    void rejectsInvalidPolicyAtStartup(int maximum) {
        context.withPropertyValues("sa-token.max-login-count=" + maximum).run(ctx ->
                assertThat(ctx.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                        .hasRootCauseMessage("sa-token.max-login-count must be -1 or a positive integer"));
    }
}
