# Aha Platform 命名规范

本规范适用于 Aha Platform 自有的仓库、Maven 模块、Java 代码、服务注册和部署配置。完整约定见[项目命名规则](../../rules/general/aha-platform-naming.md)。

## 项目标识与代码

- 项目展示名使用 **Aha Platform**，用于 README、管理台和对外文档。主域名为 `kitaha.com`，仓库名和 Maven 根项目的 `artifactId` 为 `aha-platform`。
- Maven 模块使用以 `aha-` 开头的小写连字符名称，模块目录名与 `artifactId` 一致。平台模块按职责命名，例如 `aha-platform-iam`。框架组件按能力命名，例如 `aha-redis-spring-boot-starter`。
- 自有 Maven 模块的 `groupId` 统一为 `com.kitaha`。Java 主源码和测试使用 `com.kitaha` 根包，框架位于 `com.kitaha.framework`，平台服务位于 `com.kitaha.platform.<服务>`。源码目录与包名逐段对应。

## 服务注册与部署配置

- 可运行服务的 `artifactId`、`spring.application.name` 和 Nacos 注册名一致。Feign 的 `name` 和网关的 `lb://` 目标使用被调用服务的注册名。
- 服务专属属性文件使用 `<spring.application.name>.properties`，文件名、Nacos Data ID 和导入包中的条目保持一致。Gateway 的路由和 Swagger 配置使用 `aha-platform-gateway-route.yaml` 和 `aha-platform-gateway-swagger.yaml`。共享配置使用各自的 Data ID，例如 `redis.properties`。
- 平台自有环境变量使用 `AHA_` 前缀，例如 `AHA_DB_URL`、`AHA_REDIS_HOST` 和 `AHA_GATEWAY_URL`。Spring Boot、Nacos 等组件的环境变量遵循各自的命名。
- 默认 MySQL 库名为 `aha_platform`。Compose、IAM 默认连接串和 Nacos 导入包使用同一库名。[数据库初始化脚本](../deployment/mysql/aha-platform.sql)

## IAM 命名示例

- 服务模块、应用名和注册名均为 `aha-platform-iam`。Java 包为 `com.kitaha.platform.iam`，启动类为 `IamApplication`。
- Feign 客户端模块坐标为 `com.kitaha:aha-platform-iam-api`，客户端通过 `aha-platform-iam` 发现服务。网关转发目标为 `lb://aha-platform-iam`，对外路径为 `/iam/**`。
- 专属属性文件与 Nacos Data ID 均为 `aha-platform-iam.properties`。[本地启动指南](../deployment/local-setup.md)
