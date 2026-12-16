# 项目概览

Aha Platform 是基于 Java 21 的多租户后端，采用 Apache License 2.0。项目模块和服务注册名使用 `aha-` 前缀，Java 根包和 Maven `groupId` 均为 `com.kitaha`。[项目来源](../../README.zh-CN.md#项目来源与许可)

## 代码与数据边界

- `aha-platform-gateway` 提供 IAM 路由、限流和网关管理。
- [管理台](../../frontend/README.md) 在本仓库 `frontend/` 内独立构建和部署。沿用 Wemirr 的管理业务，按 et-idea 工作区风格精简界面。范围与进度见[管理台设计](admin-console.md)和[四批交付与验收](admin-console-acceptance.md)。
- `aha-platform-iam` 负责账号密码登录、租户初始化、团队用户、组织、角色、菜单与按钮授权，以及登录和操作审计。新团队初始化时复制租户管理员角色模板及其授权。
- `aha-platform-framework` 聚合公共核心、领域基础库和 Spring Boot Starter。`aha-platform-iam-common` 定义共享 HTTP 契约，`aha-platform-feign` 提供 IAM 客户端。Controller 实现与客户端继承同一契约，分工见[内部服务 API 与 Feign 接口开发规范](../../rules/general/aha-platform-internal-api.md)。
- 租户共用数据库。IAM 使用 `tenant_id` 隔离用户、角色、组织和审计记录。用户角色关联按所属租户校验，菜单定义由平台维护。团队管理员只能授出自己已有的资源。
