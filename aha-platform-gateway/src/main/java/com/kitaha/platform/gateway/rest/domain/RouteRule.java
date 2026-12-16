package com.kitaha.platform.gateway.rest.domain;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
public class RouteRule {
    
    @NotBlank(message = "ID不能为空")
    private String id;
    @NotBlank(message = "名称不能为空")
    private String name;
    @NotBlank(message = "URI不能为空")
    private String uri;
    private Boolean status;
    private List<Predicate> predicates;
    private List<Filter> filters;
    private String description;
    private Instant createTime;
    private Integer order;
    private Boolean dynamic;
    private Boolean registered;
    
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Filter {
        
        @NotBlank(message = "名称不能为空")
        private String name;
        private List<FilterArg> args;
        
        @Data
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        public static class FilterArg {
            
            private String key;
            private String value;
        }
    }
    
    @Data
    public static class Predicate {
        
        @NotBlank(message = "名称不能为空")
        private String name;
        private List<String> args;
    }
}
