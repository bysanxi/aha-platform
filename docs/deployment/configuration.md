# Aha Platform 部署配置

## 服务与 Nacos

IAM 的应用名和注册名为 `aha-platform-iam`，默认监听端口 `15002`。Gateway 的应用名和注册名为 `aha-platform-gateway`，默认监听端口 `15000`。通过 `NACOS_ADDR` 指定 Nacos 地址，通过 `NACOS_NAMESPACE` 指定配置与服务发现的命名空间 ID，默认值为 `aha-platform`。

在目标命名空间中使用 `DEFAULT_GROUP` 的 `aha-platform-iam.properties` 和 `aha-platform-gateway.properties` 设置服务专属属性。Redis、MyBatis-Plus 等共享设置使用各自的 Data ID。[Nacos 配置包](nacos/aha-platform.zip)

## 网关路由

Gateway 将 `/iam/**` 转发到 `lb://aha-platform-iam`。配置 `StripPrefix=1` 时，Gateway 去除 `/iam` 前缀，再将剩余路径发往 IAM。业务路由使用各服务在 Nacos 中的注册名作为 `lb://` 目标。

Nacos 路由配置使用 `DEFAULT_GROUP/aha-platform-gateway-route.yaml`。远程 `spring.cloud.gateway.server.webflux.routes` 定义完整的静态路由列表，包含 `/iam/**` 和环境需要的业务路由。Gateway 的动态路由使用 Redis。[路由配置示例](nacos/aha-platform-gateway-route.yaml)

## 数据库与环境变量

MySQL 默认数据库名为 `aha_platform`。空数据目录由 Compose 创建数据库并执行[初始化 SQL](mysql/aha-platform.sql)。IAM 的数据库账号应有权访问 `aha_platform`。

- 数据库连接使用 `AHA_DB_URL`、`AHA_DB_USER` 和 `AHA_DB_PASSWORD`。
- Redis 使用 `AHA_REDIS_HOST`、`AHA_REDIS_PORT` 和 `SPRING_DATA_REDIS_PASSWORD`。
- 管理台开发代理使用 `AHA_GATEWAY_URL`。[管理台使用说明](../../frontend/README.md)

管理台业务页面位于 `frontend/apps/web-antd/src/views/et/`。菜单表的 `sys_resource.component` 使用相对于 `src/views` 的组件路径，业务组件以 `/et/` 开头。

## 部署验证

- 在 Nacos 核对 IAM 和 Gateway 实例健康，确认网关路由指向已注册的目标服务。
- 通过 `/iam/**` 验证登录和鉴权，核对业务路由和接口文档聚合。
- 业务后端引入 `com.kitaha:aha-platform-iam-api` 后，通过 Feign 验证 IAM 调用。内部管理接口的访问约束见 [IAM 使用说明](../../aha-platform-iam/README.md)。
