package com.kitaha.platform.iam.auth;

import cn.dev33.satoken.annotation.SaIgnore;
import cn.dev33.satoken.same.SaSameUtil;
import com.kitaha.platform.iam.auth.controller.DeviceExchangeController;
import com.kitaha.platform.iam.auth.controller.DeviceTokenController;
import com.kitaha.platform.iam.auth.controller.OAuthClientManagementController;
import com.kitaha.platform.iam.auth.controller.UserAccountController;
import com.kitaha.platform.iam.auth.session.SessionProtocol;
import com.kitaha.platform.iam.contract.oauth.OAuthClientApi;
import com.kitaha.platform.iam.contract.session.DeviceSessionApi;
import com.kitaha.platform.iam.feign.DeviceSessionFeign;
import com.kitaha.platform.iam.feign.OAuthClientFeign;
import com.kitaha.platform.iam.feign.UserAccountFeign;
import com.kitaha.platform.iam.feign.UserFeign;
import com.kitaha.platform.iam.system.controller.UserController;
import feign.Feign;
import feign.Response;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.cloud.openfeign.support.SpringMvcContract;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class IamHttpContractTest {

    @Test
    void accountRoutesKeepBothPrefixes() {
        assertRoutes(UserAccountFeign.class, new UserAccountController(null),
                "lookup POST /users/lookup",
                "register POST /users/register",
                "resetPassword POST /users/{userId}/password-reset",
                "mobileLogin POST /token/mobile-login");
    }

    @Test
    void userLookupRoutesKeepTheirOriginalPaths() {
        assertRoutes(UserFeign.class, new UserController(null, null),
                "findById GET /users/{id}",
                "findByIds POST /users/batch_ids",
                "pageList POST /users/page");
        assertThat(UserFeign.class.getAnnotation(FeignClient.class).dismiss404()).isTrue();
    }

    @Test
    void oauthManagementRoutesKeepTheirOriginalPaths() {
        assertRoutes(OAuthClientFeign.class, new OAuthClientManagementController(null),
                "register POST /internal/oauth2/clients",
                "find GET /internal/oauth2/clients/{clientId}",
                "bind PUT /internal/oauth2/clients/{clientId}/binding",
                "disable POST /internal/oauth2/clients/{clientId}/disable",
                "revoke POST /internal/oauth2/clients/{clientId}/revoke",
                "rotate PUT /internal/oauth2/clients/{clientId}/secret");
    }

    @Test
    void deviceServiceRoutesExcludePublicRefresh() {
        assertRoutes(DeviceSessionFeign.class, new DeviceExchangeController(null, null),
                "challenge POST /internal/device-sessions/challenge",
                "prepare POST /internal/device-sessions/prepare",
                "commit POST /internal/device-sessions/commit",
                "status POST /internal/device-sessions/status",
                "cancel POST /internal/device-sessions/cancel");
    }

    @Test
    void feignSendsExactRootAndVariablePathsWithoutNetworkAccess() {
        var paths = new ArrayList<String>();
        var clients = Feign.builder().contract(new SpringMvcContract())
                .encoder((value, type, template) -> template.body("{}"))
                .client((request, options) -> {
                    paths.add(request.httpMethod() + " " + java.net.URI.create(request.url()).getRawPath());
                    return Response.builder().request(request).status(204).reason("No Content").build();
                })
                .target(OAuthClientFeign.class, "http://iam.invalid" + OAuthClientFeign.class
                        .getAnnotation(FeignClient.class).path());

        clients.register(new OAuthClientApi.Registration("sample", "test", 1L, "sample"));
        clients.bind("sample", new OAuthClientApi.Binding(1L, "sample"));
        assertThat(paths).containsExactly("POST /internal/oauth2/clients", "PUT /internal/oauth2/clients/sample/binding");
    }

    @Test
    void accountAndOAuthBindingsReachServiceAuthentication() {
        var mvc = MockMvcBuilders.standaloneSetup(new UserAccountController(null),
                new OAuthClientManagementController(null)).build();
        try (var auth = mockStatic(SaSameUtil.class)) {
            auth.when(SaSameUtil::checkCurrentRequestToken).thenThrow(new IllegalStateException("denied"));
            assertThatThrownBy(() -> mvc.perform(post("/users/lookup").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"tenantCode":"test","type":"username","value":"sample"}
                            """))).hasRootCauseMessage("denied");
            assertThatThrownBy(() -> mvc.perform(post("/internal/oauth2/clients/sample/disable")))
                    .hasRootCauseMessage("denied");
            auth.verify(SaSameUtil::checkCurrentRequestToken, times(2));
        }
    }

    @Test
    void deviceCallsCheckServiceIdentityBeforeDispatch() throws Exception {
        var protocol = mock(SessionProtocol.class);
        var response = new MockHttpServletResponse();
        var mvc = MockMvcBuilders.standaloneSetup(new DeviceExchangeController(protocol, response)).build();
        try (var auth = mockStatic(SaSameUtil.class)) {
            auth.when(SaSameUtil::checkCurrentRequestToken).thenThrow(new IllegalStateException("denied"));
            for (String action : new String[]{"challenge", "prepare", "commit", "status", "cancel"}) {
                assertThatThrownBy(() -> mvc.perform(
                                post("/internal/device-sessions/" + action)
                                        .contentType(MediaType.APPLICATION_JSON).content("{}")))
                        .hasRootCauseMessage("denied");
            }
            auth.verify(SaSameUtil::checkCurrentRequestToken, times(5));
        }
        verifyNoInteractions(protocol);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void inheritedMappingBindsDeviceRequestBody() throws Exception {
        var protocol = mock(SessionProtocol.class);
        var mvc = MockMvcBuilders.standaloneSetup(
                new DeviceExchangeController(protocol, new MockHttpServletResponse())).build();
        try (var auth = mockStatic(SaSameUtil.class)) {
            mvc.perform(post("/internal/device-sessions/prepare").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"sessionRef":"ref","stagedDigest":"digest","proof":"proof"}
                            """)).andExpect(status().isOk());
            auth.verify(SaSameUtil::checkCurrentRequestToken);
        }
        verify(protocol).prepare(new DeviceSessionApi.Request(null, "ref", "digest", "proof"));
    }

    @Test
    void publicRefreshBindsProofAndRetainsItsOwnErrorHandling() throws Exception {
        var protocol = mock(SessionProtocol.class);
        var response = new MockHttpServletResponse();
        var mvc = MockMvcBuilders.standaloneSetup(new DeviceTokenController(protocol, response),
                new DeviceExchangeController(protocol, response)).build();
        assertThat(DeviceTokenController.class.getMethod("refresh", DeviceTokenController.Refresh.class, String.class)
                .isAnnotationPresent(SaIgnore.class)).isTrue();
        mvc.perform(post("/token/device/refresh").header("DPoP", "proof").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sessionRef":"ref","operationId":"op","refreshToken":"test"}
                        """)).andExpect(status().isOk());
        verify(protocol).refresh("ref", "op", "test", "proof");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        for (String path : new String[]{"/token/device/refresh", "/internal/device-sessions/prepare"}) {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{"))
                    .andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control", "no-store"));
        }
        mvc.perform(post("/internal/device-sessions/token/device/refresh")).andExpect(status().isNotFound());
        verifyNoMoreInteractions(protocol);
    }

    @Test
    void accountEndpointValidatesTheBusinessRequest() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new UserAccountController(null)).build();
        var result = mvc.perform(post("/users/lookup").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenantCode":"","type":"username","value":"test"}
                                """))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(result.getResolvedException()).isInstanceOfSatisfying(MethodArgumentNotValidException.class,
                error -> assertThat(error.getBindingResult().getFieldError("tenantCode")).isNotNull());
    }

    private void assertRoutes(Class<?> client, Object controller, String... expected) {
        assertThat(client.getDeclaredMethods()).isEmpty();
        var context = MockMvcBuilders.standaloneSetup(controller).build()
                .getDispatcherServlet().getWebApplicationContext();
        var handlers = context.getBean(RequestMappingHandlerMapping.class).getHandlerMethods();
        var metadata = new SpringMvcContract().parseAndValidateMetadata(client);
        Set<String> names = new HashSet<>();
        String prefix = client.getAnnotation(FeignClient.class).path();
        var routes = metadata.stream().map(method -> {
            String name = method.method().getName();
            names.add(name);
            return name + " " + method.template().method() + " " + prefix + method.template().url();
        }).toList();
        assertThat(routes).containsExactlyInAnyOrder(expected);

        Set<String> serverRoutes = new HashSet<>();
        handlers.forEach((mapping, handler) -> {
            String name = handler.getMethod().getName();
            if (client == UserFeign.class && !names.contains(name)) return;
            for (var method : mapping.getMethodsCondition().getMethods()) {
                for (String path : mapping.getPatternValues()) {
                    serverRoutes.add(name + " " + method.name() + " " + path);
                }
            }
        });
        assertThat(serverRoutes).containsExactlyInAnyOrder(expected);
    }
}
