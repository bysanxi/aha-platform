# Aha Platform 项目命名规则

项目展示名为 **Aha Platform**，用于 README、管理台和对外文档。主域名为 `kitaha.com`，仓库标识为 `aha-platform`。自有 Maven 模块、Java 代码和服务配置遵循以下约定。

## Maven 模块

- 模块目录名与 POM 的 `artifactId` 相同。名称以 `aha-` 开头，使用小写英文和连字符，例如 `aha-platform-gateway`。
- 平台级模块采用 `aha-platform-<职责>`，如 `aha-platform-dependencies`、`aha-platform-framework`、`aha-platform-feign`、`aha-platform-iam` 和 `aha-platform-gateway`。平台服务的 Feign 客户端模块采用 `aha-platform-<服务>-api`，例如 `aha-platform-feign/aha-platform-iam-api`。IAM 服务端和客户端共享的 Java 业务接口及数据类型放在根目录的 `aha-platform-iam-common`，按职责使用 `com.kitaha.platform.iam.contract.account`、`com.kitaha.platform.iam.contract.oauth` 等包。共享接口的映射、参数绑定和实现分工见[内部服务 API 与 Feign 接口开发规范](aha-platform-internal-api.md)。
- 自有 Maven 项目统一使用 `com.kitaha` 作为 `groupId`，包括根项目、框架组件和 Feign 聚合 POM。

## 框架子模块

在 `aha-platform-framework/` 下，可独立使用的基础类型放入 `aha-framework-core`。提供 Spring Boot 自动配置的模块采用 `aha-<能力>-spring-boot-starter`。`<能力>` 写实际职责或技术名，如 `redis`、`security`、`feign`、`mybatis-plus`。

- `aha-framework-core` 提供基础实体、异常和工具类。
- `aha-platform-spring-boot-starter` 是业务服务的统一接入依赖，聚合 Web、数据库、Redis、安全与 Feign 能力。
- `aha-mybatis-plus-spring-boot-starter` 提供持久层、多租户隔离和数据权限。
- `aha-redis-spring-boot-starter` 提供 Redis 缓存、分布式锁和限流。
- `aha-security-spring-boot-starter` 提供认证和鉴权集成。
- `aha-feign-spring-boot-starter` 提供 Feign 调用增强。IAM 专用的 Feign 客户端和请求拦截器配置放在 `aha-platform-iam-api`。

## Java 包

自有源码和测试使用 `com.kitaha` 根包，目录层级与 `package` 声明逐段对应。框架代码位于 `com.kitaha.framework`，服务代码位于 `com.kitaha.platform.<服务>`，业务 Feign 契约跟随目标服务。以 IAM 为例，启动类为 `com.kitaha.platform.iam.IamApplication`，客户端接口为 `com.kitaha.platform.iam.feign.UserFeign`。

## 服务发现与配置

可运行服务的 `spring.application.name`、Nacos 注册名与该服务的 `artifactId` 一致。`@FeignClient` 的 `name` 和网关的 `lb://` 目标引用注册名。IAM 的注册名是 `aha-platform-iam`，网关目标写作 `lb://aha-platform-iam`，对外 HTTP 路径为 `/iam/**`。

服务专属配置使用 `<spring.application.name>.properties`。本地文件、Nacos Data ID、导入包内的文件名及其 `.metadata.yml` 条目要一致，例如 `aha-platform-iam.properties`。Gateway 的路由和 Swagger 分别使用 `aha-platform-gateway-route.yaml` 和 `aha-platform-gateway-swagger.yaml`。共享配置沿用各自的 Data ID，例如 `redis.properties`。

平台自有环境变量使用 `AHA_` 前缀，例如 `AHA_DB_URL` 和 `AHA_GATEWAY_URL`。Spring Boot、Nacos 等外部组件的环境变量遵循各自的命名约定。

默认 MySQL 数据库名为 `aha_platform`，由 Compose、IAM 默认连接串和 Nacos 导入包共同引用。初始化脚本为 `docs/deployment/mysql/aha-platform.sql`。

## 重命名时核对

1. 改模块名时，同步修改目录、`artifactId`、聚合 POM 的 `<module>`、父 POM 引用、依赖管理和调用方依赖，更新受影响的 IDE 配置与文档示例。
2. 改 Java 包时，同步移动主源码和测试目录，并检查 `import`、启动类、Spring 和 Feign 扫描路径、`AutoConfiguration.imports`、MyBatis XML 命名空间、类型名和 Mapper 资源路径。
3. 改服务名时，同时核对 Feign 目标、网关路由、接口文档聚合配置，以及本地配置与 Nacos 导入包。构建并验证通过网关访问目标服务。
4. 从仓库根目录运行 `mvn clean package -DskipTests=false`，检查受影响模块的 JAR 名称、Maven 坐标和应用包内依赖。
