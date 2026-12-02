package com.kitaha.platform.iam.tenant.domain.dto.req;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.hibernate.validator.constraints.Length;

@Data
public class TenantSaveReq {
    
    @NotBlank(message = "租户编码不能为空")
    @Length(min = 2, max = 6, message = "租户编码长度 {min} - {max} 之间")
    @Schema(description = "租户编码")
    private String code;
    
    @NotBlank(message = "租户名称不能为空")
    @Length(min = 2, max = 30, message = "租户名称长度 {min} - {max} 之间")
    @Schema(description = "租户名称")
    private String name;
    
    @NotNull(message = "租户类型不能为空")
    @Schema(description = "租户类型")
    private Integer type;
    
    @NotNull(message = "认证状态不能为空")
    @Schema(description = "认证状态")
    private Boolean status;
    
    @Length(min = 2, max = 8, message = "租户简称长度 {min} - {max} 之间")
    @Schema(description = "租户简称")
    private String alias;
    
    @Length(min = 2, max = 256, message = "租户LOGO长度 {min} - {max} 之间")
    @Schema(description = "LOGO")
    private String logo;
    
    @Length(min = 2, max = 30, message = "租户邮箱长度 {min} - {max} 之间")
    private String email;

    @NotBlank(message = "租户联系人不能为空")
    @Length(min = 2, max = 30, message = "联系人长度 {min} - {max} 之间")
    @Schema(description = "联系人")
    private String contactPerson;

    @NotBlank(message = "租户联系方式不能为空")
    @Length(min = 2, max = 30, message = "联系方式长度 {min} - {max} 之间")
    @Schema(description = "联系方式")
    private String contactPhone;
    
    @Schema(description = "描述")
    @Length(min = 2, max = 256, message = "租户描述度为 {min} - {max} 之间")
    private String description;
}
