package com.kitaha.platform.iam.auth.domain.dto.req;

import com.kitaha.platform.iam.contract.account.WebLoginProof;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.ToString;

@Data
@Schema(name = "LoginReq", description = "登录类")
public class LoginReq {
    
    @NotBlank(message = "租户编码不能为空")
    @Schema(description = "租户编码", example = "0000")
    private String tenantCode;
    
    @NotBlank(message = "用户名不能为空")
    @Schema(description = "用户名", example = "admin")
    private String username;
    
    @NotBlank(message = "密码不能为空")
    @Schema(description = "密码", accessMode = Schema.AccessMode.WRITE_ONLY)
    @ToString.Exclude
    private String password;
    
    @NotBlank(message = "登录类型不能为空")
    @Schema(description = "登录类型", example = "password")
    private String loginType;
    
    @NotBlank(message = "客户端ID不能为空")
    @Schema(description = "客户端ID", example = "pc-web")
    private String clientId;
    
    @Schema(description = "非公共客户端必填。公共 Web 客户端不传", accessMode = Schema.AccessMode.WRITE_ONLY)
    @ToString.Exclude
    private String clientSecret;

    @ToString.Exclude
    @Schema(accessMode = Schema.AccessMode.WRITE_ONLY)
    private WebLoginProof webLogin;
}
