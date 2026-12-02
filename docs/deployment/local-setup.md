# Aha Platform 本地启动

先运行 `mvn -version`，确认 Maven 使用 JDK 21。如果显示 Java 17，在当前终端将 `JAVA_HOME` 指向 JDK 21 的安装目录，并将其 `bin` 目录放在 `PATH` 首位。使用 IntelliJ IDEA 时，将 Project SDK 设为 JDK 21，并在 Maven Runner 中选择 Project SDK。

在仓库根目录构建并启动 MySQL、Redis 和 Nacos。首次使用空 MySQL 数据卷时，Compose 会创建 `aha_platform` 数据库并执行 [初始化 SQL](mysql/aha-platform.sql)。

```shell
mvn -DskipTests package
docker compose -f docs/deployment/docker/docker-compose.yml up -d
```

Compose 项目名为 `et-platform`。IAM 和 Gateway 的默认 Nacos 命名空间 ID 为 `aha-platform`。首次使用时，在 Nacos 控制台创建该命名空间，并将 [Nacos 配置包](nacos/aha-platform.zip) 导入其中。使用其他命名空间时，将两个服务的 `NACOS_NAMESPACE` 设为对应的命名空间 ID。

在仓库根目录打开两个终端，分别启动 IAM 和 Gateway。

```shell
java -jar aha-platform-iam/target/aha-platform-iam.jar
```

```shell
java -jar aha-platform-gateway/target/aha-platform-gateway.jar
```

Gateway 默认监听 `15000`，将 `/iam/**` 转发到 IAM。IAM 默认监听 `15002`。开发环境预置平台租户 `0000` 和内部团队租户 `8888`。两者的演示账号均为 `admin`，初始密码为 `123456`。部署到实际团队环境时应更换演示凭据。

服务包含本地开发配置。支持通过环境变量设置 `NACOS_ADDR`、`AHA_DB_URL`、`AHA_DB_USER`、`AHA_DB_PASSWORD`、`AHA_REDIS_HOST`、`AHA_REDIS_PORT` 以及 `SPRING_DATA_REDIS_PASSWORD`。配置项及路由约定见[部署配置](configuration.md)。
