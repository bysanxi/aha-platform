package com.kitaha.framework.db.mybatisplus.page;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 分页参数
 *
 * @since 2020-07-08
 */
@Data
@Slf4j
@Schema(description = "分页对象")
public class PageRequest {

    @Schema(description = "当前页码", example = "1")
    @Parameter(description = "当前页码", example = "1")
    private long current = 1;

    @Schema(description = "分页大小", example = "20")
    @Parameter(description = "分页大小", example = "20")
    private long size = 10;

    @Schema(description = "排序字段", example = "id")
    @Parameter(description = "排序字段")
    private String column;

    @Schema(description = "排序规则", example = "true")
    @Parameter(description = "排序规则")
    private Boolean asc = true;

    @JsonIgnore
    public <T> Page<T> buildPage() {
        PageRequest params = this;
        if (StringUtils.isBlank(params.getColumn())) {
            return new Page<>(params.getCurrent(), params.getSize());
        }
        Page<T> page = new Page<>(params.getCurrent(), params.getSize());
        List<OrderItem> orders = new ArrayList<>();
        // 简单的 驼峰 转 下划线
        String column = StrUtil.toUnderlineCase(params.getColumn());
        orders.add(params.getAsc() ? OrderItem.asc(column) : OrderItem.desc(column));
        page.setOrders(orders);
        return page;
    }
}
