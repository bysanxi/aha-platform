# Aha Platform 本地启动

先运行 `mvn -version`，确认 Maven 使用 JDK 21。如果显示 Java 17，在当前终端将 `JAVA_HOME` 指向 JDK 21 的安装目录，并将其 `bin` 目录放在 `PATH` 首位。使用 IntelliJ IDEA 时，将 Project SDK 设为 JDK 21，并在 Maven Runner 中选择 Project SDK。

在仓库根目录构建并启动 MySQL、Redis 和 Nacos。首次使用空 MySQL 数据卷时，Compose 会创建 `aha_platform` 数据库并执行 [初始化 SQL](mysql/aha-platform.sql)。

```shell
mvn -DskipTests package
docker compose -f docs/deployment/docker/docker-compose.yml up -d
```

Compose 项目名为 `et-platform`。IAM 和 Gateway 的默认 Nacos 命名空间 ID 为 `aha-platform`。首次使用时，在 Nacos 控制台创建该命名空间，并将 [Nacos 配置包](nacos/aha-platform.zip) 导入其中。使用其他命名空间时，将两个服务的 `NACOS_NAMESPACE` 设为对应的命名空间 ID。

需要联调桌面端时，在本机开发命名空间的 `DEFAULT_GROUP/aha-platform-iam.properties` 增加以下一行，保留其余配置。每次重新导入通用配置包后请核对该项。

```properties
extend.public-api-origin=http://127.0.0.1
```

通过 IntelliJ IDEA MCP 查询当前项目的运行配置，按[本地后端服务控制](../../rules/general/aha-platform-multi-instance.md#本地后端服务控制)核对已有实例。依次使用 `IamApplication` 和 `GatewayApplication`，无需额外的 Profile 参数。若已运行的 IAM 需要加载新入口，通过 IDEA MCP 重启对应实例。访问链路和部署环境取值见[桌面登录入口](configuration.md#桌面登录入口)。

Gateway 默认监听 `15000`，将 `/iam/**` 转发到 IAM。IAM 默认监听 `15002`。开发环境预置平台租户 `0000` 和内部团队租户 `8888`。两者的演示账号均为 `admin`，初始密码为 `123456`。部署到实际团队环境时应更换演示凭据。

服务包含本地开发配置。支持通过环境变量设置 `NACOS_ADDR`、`AHA_DB_URL`、`AHA_DB_USER`、`AHA_DB_PASSWORD`、`AHA_REDIS_HOST`、`AHA_REDIS_PORT` 以及 `SPRING_DATA_REDIS_PASSWORD`。配置项及路由约定见[部署配置](configuration.md)。

## 启动管理台

按[管理台本地开发](../../frontend/README.md#本地开发)在 `frontend` 执行 `pnpm run dev`，打开[本地管理台](http://127.0.0.1:5667/)。确认浏览器请求经过 `/api` 代理到当前 Gateway。联调前核实代理目标与测试租户，避免在共享环境执行初始化、重置密码或变更网关规则。
