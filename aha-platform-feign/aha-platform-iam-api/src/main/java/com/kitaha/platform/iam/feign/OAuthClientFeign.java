package com.kitaha.platform.iam.feign;

import com.kitaha.framework.commons.FeignConstants;
import com.kitaha.platform.iam.configure.IamServiceFeignConfiguration;
import com.kitaha.platform.iam.contract.oauth.OAuthClientApi;
import org.springframework.cloud.openfeign.FeignClient;

@FeignClient(name = FeignConstants.AUTH_FEIGN_NAME, contextId = "oauthClientManagement",
        configuration = IamServiceFeignConfiguration.class)
public interface OAuthClientFeign extends OAuthClientApi {
}
