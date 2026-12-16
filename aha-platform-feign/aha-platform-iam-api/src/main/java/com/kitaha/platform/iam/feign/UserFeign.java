package com.kitaha.platform.iam.feign;

import com.kitaha.framework.commons.FeignConstants;
import com.kitaha.platform.iam.contract.user.UserApi;
import org.springframework.cloud.openfeign.FeignClient;

@FeignClient(name = FeignConstants.AUTH_FEIGN_NAME, path = UserApi.PATH, dismiss404 = true)
public interface UserFeign extends UserApi {
}
