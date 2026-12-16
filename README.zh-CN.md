# Aha Platform

[English](README.md) · 简体中文

Aha Platform（`aha-platform`）是多租户 Java 后端及管理台，提供统一登录、租户数据隔离、团队成员与组织管理、角色授权，以及登录和操作审计。项目使用 `kitaha.com` 域名。

## 核心能力

- **租户隔离。** 团队以租户为单位初始化组织、管理员和默认角色。租户共用数据库，IAM 按 `tenant_id` 隔离用户、组织、角色和审计记录。
- **身份与权限。** 支持账号密码登录、成员与角色管理、菜单和按钮授权，以及按角色设置数据访问范围。
- **服务接入。** Gateway 提供 IAM 路由、限流和网关管理。业务服务可复用框架组件，并通过 Feign 调用 IAM 用户查询接口。

## 模块

- `aha-platform-iam` 提供认证、租户管理和权限管理服务。
- [`aha-platform-iam-common`](aha-platform-iam-common/README.md) 定义用户查询、账户、OAuth 客户端和设备会话的共享 HTTP 契约及数据类型。见[内部服务 API 与 Feign 接口开发规范](rules/general/aha-platform-internal-api.md)。
- `aha-platform-gateway` 提供统一入口，将 `/iam/**` 请求转发到 IAM。
- `aha-platform-framework` 提供公共核心、Web、MyBatis-Plus、Redis、安全和 Feign 组件。
- `aha-platform-feign` 聚合 Feign 客户端，目前包含 `aha-platform-iam-api`。
- `aha-platform-dependencies` 统一管理依赖版本和 Maven 构建配置。
- `frontend` 提供 Aha Platform 的 Vue 3 管理台。

## 开发与部署

项目使用 JDK 21、Maven、Spring Boot 4.0.3 和 Spring Cloud 2025.1.3。本地开发环境通过 Docker Compose 启动 MySQL、Redis 和 Nacos。

- [项目概览](docs/design/project-overview.md)
- [IAM 接口与使用说明](aha-platform-iam/README.md)
- [本地启动](docs/deployment/local-setup.md)
- [前端启动与构建](frontend/README.md)
- [管理台设计](docs/design/admin-console.md) · [前端开发规范](rules/frontend/admin-console.md) · [四批交付与验收](docs/design/admin-console-acceptance.md)
- [部署配置](docs/deployment/configuration.md)

## 项目来源与许可

Aha Platform 后端基于 Wemirr Platform 的 `v4-dev` 分支提交 `0618bbd5`，采用 Apache License 2.0。配套前端基于 Wemirr Platform UI，采用 MIT 许可证。感谢上游作者及贡献者。[Wemirr Platform](https://github.com/battcn/wemirr-platform) · [基线提交](https://github.com/battcn/wemirr-platform/commit/0618bbd51e65bafb293282af497ab9e4a1c64564) · [后端许可证](LICENSE) · [前端来源与许可](frontend/README.md#来源与许可)

上游版权署名为 `Copyright [2023] [WEMIRR-PLATFORM]`。
