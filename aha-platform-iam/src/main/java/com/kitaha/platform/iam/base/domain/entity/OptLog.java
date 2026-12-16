package com.kitaha.platform.iam.base.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.OrderBy;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.kitaha.framework.boot.log.AccessLogInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("c_opt_log")
@JsonIgnoreProperties({"request", "response", "message", "token", "uri", "action", "trace"})
public class OptLog extends AccessLogInfo {
    
    @TableId(type = IdType.ASSIGN_ID)
    @OrderBy
    private Long id;

    @Override
    public Boolean getStatus() {
        // Reads use the stored flag; the query deliberately omits the exception text.
        return status != null ? status : super.getStatus();
    }
    
}
