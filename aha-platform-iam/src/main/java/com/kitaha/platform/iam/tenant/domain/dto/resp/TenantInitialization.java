package com.kitaha.platform.iam.tenant.domain.dto.resp;

public record TenantInitialization(long roots, long admins, long roles, long grants, long users) {
}
