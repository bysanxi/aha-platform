# Aha Platform 部署配置

## 服务与 Nacos

IAM 的应用名和注册名为 `aha-platform-iam`，默认监听端口 `15002`。Gateway 的应用名和注册名为 `aha-platform-gateway`，默认监听端口 `15000`。通过 `NACOS_ADDR` 指定 Nacos 地址，通过 `NACOS_NAMESPACE` 指定配置与服务发现的命名空间 ID，默认值为 `aha-platform`。

在目标命名空间中使用 `DEFAULT_GROUP` 的 `aha-platform-iam.properties` 和 `aha-platform-gateway.properties` 设置服务专属属性。Redis、MyBatis-Plus 等共享设置使用各自的 Data ID。[Nacos 配置包](nacos/aha-platform.zip)

## 用户登录额度

IAM 包内 [security.yaml](../../aha-platform-iam/src/main/resources/security.yaml) 显式设置 `sa-token.max-login-count: -1`，默认不限。升级前如果依赖框架原有的隐式上限，请先在对应环境的 Nacos `DEFAULT_GROUP/aha-platform-iam.properties` 中写明要保留的正整数。无需改 Gateway 或业务服务。

| 配置 | 生效行为 |
| --- | --- |
| `sa-token.max-login-count=-1` | 关闭数量限制。会话校验、到期、撤销与审计保持生效 |
| `sa-token.max-login-count=5` | 同一登录主体的普通登录和桌面登录合计最多 5 条。可替换为任意正整数 |
| `0` 或小于 `-1` | IAM 启动失败，请修正后再启动 |

保持 `sa-token.is-concurrent=true` 和 `sa-token.is-share=false`。不同 Web 登录独立计数，共用同一登录态的标签页计一次。桌面首次授权依赖已登录的浏览器，Web 与桌面各占一条，使用此流程至少留两个名额。满额时如果浏览器也需要新登录，仍会被拒绝。OAuth `client_credentials` 即使绑定了业务用户也不占名额，详见[屏幕终端接入边界](../design/unified-login-sessions.md#屏幕显示终端与客户端凭据)。

变更时统一所有 IAM 实例的配置，暂停新登录流量，重启并核对各实例后再恢复。下调上限不会挤出原登录。达到或超过上限时，仍可凭当前有效 Web 登录重新认证并等额替换、替换同一安装的桌面登录、续期、退出和撤销。降至上限以下才可新增。

**统一会话版本切换。** 先暂停登录及受保护流量，更新 IAM、平台安全组件和契约、使用方服务及客户端。[统一用户访问令牌](../design/unified-login-sessions.md#用户访问令牌)由平台安全组件解析。认证 Redis 按 `aha:iam:session:<scope>:<subject>` 存储。开发阶段不为会话键追加版本号，不读取、迁移或双写旧数据。需配套重新编译安全组件及其调用方，包含平台启动组件、系统服务和提供桌面专用接口的助手服务。不要混跑新旧鉴权实例，不清空 Redis，无需数据库表变更。切换后旧凭据失效，用户需重新登录。核对各副本配置、同端替换、跨节点撤销和无关会话保留后再恢复流量。回滚须整组切换并隔离旧凭据。详见[统一会话设计](../design/unified-login-sessions.md)。

## 桌面登录入口

在对应环境的 Nacos 命名空间中编辑 `DEFAULT_GROUP/aha-platform-iam.properties`，发布后重启 IAM。该配置只由 IAM 读取，不要求指定 Spring Profile。

- 本机联调使用 `extend.public-api-origin=http://127.0.0.1`。该地址对应本机 Nginx 的 80 端口。不要加端口或末尾斜杠，不要填写前端开发服务器或 Gateway 的内部地址。
- 共享测试和正式环境使用桌面实际访问的 HTTPS 源，如 `extend.public-api-origin=https://api.example.com`。Nginx 可终止 TLS。不要填写用户信息、路径、查询参数或片段。
- 通用配置包不预设本机地址。缺省或留空时仍可使用普通 Web 登录和会话管理，桌面签发和续期不可用。所有环境都拒绝固定回环地址以外的 HTTP 地址。发布前核对目标命名空间及[入口契约](../design/device-session-v2-contract.md#外部入口与会话作用域)。

## 网关路由

Gateway 将 `/iam/**` 转发到 `lb://aha-platform-iam`。配置 `StripPrefix=1` 时，Gateway 去除 `/iam` 前缀，再将剩余路径发往 IAM。业务路由使用各服务在 Nacos 中的注册名作为 `lb://` 目标。

Nacos 路由配置使用 `DEFAULT_GROUP/aha-platform-gateway-route.yaml`。远程 `spring.cloud.gateway.server.webflux.routes` 定义完整的静态路由列表，包含 `/iam/**` 和环境需要的业务路由。Gateway 的动态路由使用 Redis。[路由配置示例](nacos/aha-platform-gateway-route.yaml)

## 多实例部署与验收

适用于同一环境同时运行多个 Gateway 和 IAM。开发要求见[平台多实例开发规范](../../rules/general/aha-platform-multi-instance.md)。本节不要求新增多实例开关、数据库表或独立 Spring Profile。

### 发布前逐项核对

1. **入口与发现**。让入口负载均衡器覆盖所有健康 Gateway，核对 Nacos 注册地址、相同服务名、组和命名空间。每个 JVM 需有独立可达的地址与端口组合。通过服务发现访问所有健康 IAM，无需粘性会话。单一 Gateway 地址不能提供入口容灾。
2. **IAM**。所有副本使用相同的外部 HTTPS 源、Sa-Token 登录类型、序列化、账号策略、内部调用认证配置、共享数据库、认证 Redis 及作用域。确保 Redisson 锁指向同一协调库，核对时间同步和故障切换的读写一致性。详见[认证状态](../design/device-session-v2-contract.md#多实例下的认证状态)。
3. **Gateway**。所有副本使用相同的静态路由配置和动态路由来源。Redis 模式下共用同一个网关 Redis 逻辑库。现有 `gateway_dynamic_route` 与 `gateway:rule:route` 是固定键，不同环境须隔离。该库与 IAM 认证库的职责不同。不要依赖 Nacos 命名空间自动隔离 Redis 键。
4. **版本**。核对实际构建版本和安全组件校验值。逐台摘流、更新、检查健康后恢复流量。认证库、入口或协议不一致时先停止混跑，按同一版本整组切换。回滚时恢复匹配的配置和制品，验证撤销及旧凭据拒绝。只构建平台不会更新已运行服务中打包的依赖。

### Redis 动态路由

管理接口发布时按 ID 覆盖已发布定义，下线时直接删除，写入端随后核对本机缓存。每个 Gateway 在启动约 5 秒后开始按 5 秒固定延迟读取整个已发布 Hash 并比较快照，变化时发出本地刷新事件。刷新异常或收到失败事件后重试。静态 Nacos 路由不走此轮询。查询列表时，实例本地尚未发现目标服务只影响当前展示，不会触发下线。

这是最终一致的配置分发。正常情况下其他节点在下一轮核对后更新，5 秒是轮询间隔，实际还需考虑 Redis、调度与加载耗时。不要用动态下线替代即时授权撤销。估算每轮读取量时按已发布定义总大小乘以实例数，监控刷新异常、耗时和各节点路由差异。管理规则与已发布定义使用两个 Hash，暂不保证跨 Hash 事务。对同一 ID 的编辑、发布、下线和删除应串行操作，写入中断后核对实际生效路由和管理记录。

### 验收清单

- 至少两个独立 Gateway 和两个独立 IAM，关闭粘性，按脱敏实例标识确认流量确实换节点。换节点做挑战、准备、提交、查询、续期及撤销。对比各节点会话数与访问结果，检查旧代次被拒绝。
- 在隔离环境验证最后一个名额的并发争用、响应丢失后的同操作重试、认证库不可达与恢复。摘掉一个 IAM 后验证剩余节点可继续处理。禁止用生产账号做撤销或故障注入。
- 用临时路由验证 A 发布、B 更新和 A 下线，观测其他节点自动收敛。单个节点服务发现暂缺时查询列表，确认已发布定义未被删除。模拟 Redis 短时不可达，恢复后再次核对。逐台重启并核对冷启动缓存。

### 平台隔离回归记录

2026-12-16，L07 使用 JDK 21 在独立源码副本中离线执行。统一访问令牌后 IAM 81 项、Gateway 30 项定向测试通过，无失败、错误或跳过。以下命令在仓库根目录运行，将示例中的 Redis 可执行文件路径替换成本机路径。未提供该参数时独立 Redis 用例会跳过。测试自行在回环地址启停无持久化的临时 Redis。

```powershell
mvn -o -pl aha-platform-iam,aha-platform-gateway -am test `
  '-DskipTests=false' '-Dsurefire.failIfNoSpecifiedTests=false' `
  '-Dsession.test.redisExecutable=C:/tools/redis-server.exe' `
  '-Dtest=InstallationProofTest,DeviceSessionsTest,LoginCapacityTest,RedisDeviceSessionStoreTest,IamHttpContractTest,IamPermissionsTest,PasswordLoginServiceTest,AsyncExecutorTest,PasswordEncoderHelperTest,OAuthClientTokensTest,UserPagingContractTest,UserRemoteLookupTest,RedisRouteSyncTest,IamServiceEndpointFilterTest,ErrorHandlerConfigurationTest,GatewayManagementAccessTest'
```

IAM 在同一 JVM 内使用两个协议对象、独立 Lettuce 连接和 Redisson 客户端，共用隔离的 Sa 登录逻辑与模拟权限数据。覆盖交叉签发、签名入口不一致、证明重放、续期恢复、撤销及不同 Redis 库。Gateway 使用两个独立 Spring 上下文、真实路由缓存、定时刷新及临时 Redis 验证跨节点发布与删除，另用模拟测试覆盖更新、刷新失败和服务发现缺项。

[独立 JVM 测试](../../aha-platform-iam/src/test/java/com/kitaha/platform/iam/auth/session/SessionProcessFixture.java)由 `RedisDeviceSessionStoreTest` 启动，每个子进程独立建立 Lettuce 连接，只共享测试专用 Redis。

- Web 与桌面使用相同格式的访问令牌，验证已登记的终端类型及撤销后访问失效。同组 Redis 测试验证缺失、格式错误、未知类型和过期的访问记录均被拒绝。
- Web 与桌面进程同时争一个名额，只有一个提交成功，另一个收到名额已满，最终有效数为一。
- 父进程登记 Web 并准备桌面授权，子进程提交桌面并轮换续期后退出。父进程使用同一操作重试，返回已处理，轮换序号仍为一。
- 冷启动另一进程从共享状态列出两个会话，以 Web 身份撤销桌面。原进程通过安全组件复核桌面访问失效、续期被拒绝，Web 仍有效。

此项覆盖 IAM 会话存储与访问校验，不启动完整 IAM 或 Gateway 应用。现网切换前仍须验证双 IAM 和双 Gateway 进程、真实负载均衡、Nacos、数据库、Redis 主从切换及滚动发布。

## 数据库与环境变量

MySQL 默认数据库名为 `aha_platform`。空数据目录由 Compose 创建数据库并执行[初始化 SQL](mysql/aha-platform.sql)。IAM 的数据库账号应有权访问 `aha_platform`。

- 数据库连接使用 `AHA_DB_URL`、`AHA_DB_USER` 和 `AHA_DB_PASSWORD`。
- Redis 使用 `AHA_REDIS_HOST`、`AHA_REDIS_PORT` 和 `SPRING_DATA_REDIS_PASSWORD`。
- 管理台开发代理使用 `AHA_GATEWAY_URL`。[管理台使用说明](../../frontend/README.md)

## 管理台部署

在本仓库 `frontend/` 运行 `pnpm run build` [构建管理台](../../frontend/README.md#构建)，输出 `frontend/dist/`，使用站点根路径和 hash 路由。完成[第四批验收](../design/admin-console-acceptance.md)后再切换生产。先升级全部 IAM 和 Gateway 实例，核对资料回读、日志查询的租户范围和字段、网关对内部日志写入接口的拦截。保留上一版已验证的完整产物和配套 IAM 配置。开发代理的 `AHA_GATEWAY_URL` 不会配置生产服务器，部署时单独设置同源反向代理。

| 浏览器请求 | 转发至同一环境的 Gateway |
| --- | --- |
| `/api/iam/token/userinfo` | `/iam/token/userinfo` |
| `/api/gateway/rules/routes` | `/gateway/rules/routes` |

代理只去掉开头的 `/api`，保留请求方法、查询参数、请求体和鉴权头。接口错误不能回退到前端首页。发布前核对 [Web 登录客户端](../design/admin-console.md#web-登录与退出)与 IAM 注册信息，确认网关管理接口具有服务端授权保护。不要向浏览器转发内部服务凭据。

管理台业务页面位于 `frontend/src/views/`。菜单表的 `sys_resource.component` 保留原有 `/et/` 标识，由[页面注册表](../../frontend/src/auth/access.ts)映射到本地组件。部署已有环境时核对[菜单与组件映射](../design/admin-console.md#导航与资源映射)，保留租户和角色已分配的资源，按[交付验收](../design/admin-console-acceptance.md)复测直达与刷新。

### 轻量管理台联调

存量库若仍使用 `/wemirr/` 组件标识，执行[内置菜单组件迁移](mysql/upgrades/admin-menu-components.sql)并刷新页面。脚本仅修正 `pc-web` 下路径、权限码、旧组件标识都匹配的十项内置菜单，保留 ID、层级、可见性和角色授权，可重复执行。新库已使用 `/et/`，无需执行。如果侧栏仅有个人资料，先核对当前账号的菜单、组件标识和功能权限，再检查是否缺少授权。

1. 新库通过[初始化 SQL](mysql/aha-platform.sql)注册 `aha-admin-web`。已有库单独执行[公共客户端增量脚本](mysql/upgrades/admin-web-client.sql)，不要重跑整库初始化。脚本不会改写同名记录。核对认证方法 `none`、授权类型 `password`、无密钥、已启用且未删除。若已有其他用途的同名记录，先解决注册冲突。
2. 所有 IAM 副本均升级到支持公共客户端的版本后，再接入轻量管理台。旧 IAM 仍要求提交密钥，混合版本会导致登录间歇失败。保留原有客户端注册信息，回退前端时使用原管理台的配套产物。
3. 按[本地开发](../../frontend/README.md#本地开发)启动。轻量管理台监听 5667，开发代理默认连接 `http://localhost:15000`，可在启动终端设置 `AHA_GATEWAY_URL`。验证 `/api/iam/token/login` 不发送客户端密钥，刷新后能重新加载菜单和权限，退出后旧会话被拒绝。
4. 轻量构建输出 `frontend/dist/`，使用站点根路径和 hash 路由。按上节配置同源代理。迁移期间仅供独立联调，不能覆盖完整管理台的生产入口。

### 网关管理联调

1. 本地后端按[服务控制规范](../../rules/general/aha-platform-multi-instance.md#本地后端服务控制)使用 IDEA MCP。检查 Redis 已有路由、限流和限访数据，新版开始执行启用的规则。预先排除影响登录、业务入口的旧规则，保留恢复基线。核对节点时区和时钟一致。经过反向代理时，按 IP 计数和限访可能命中整个代理的来源地址。
2. 升级全部 Gateway 后再开放管理入口。确保节点可以发现 IAM、访问共享 Redis。仅 Redis 动态路由模式提供路由管理。反向代理须保留 Authorization 和响应头 `X-Aha-Gateway-Management: 1`，禁止缓存管理结果。该响应头用于前端识别接口版本，实际权限由服务端逐次核验。
3. 新库初始化已包含写权限。已有库串行执行一次[网关管理权限升级脚本](mysql/upgrades/gateway-management-permissions.sql)。默认仅为租户 1 中已持有相应菜单的 `PLATFORM-ADMIN` 管理员角色补充对应按钮。核对现有授权并刷新管理台。未登录和缺少权限时分别验证 401 与 403，IAM 核验失败返回 503。
4. 在独立路径验证路由发布和下线、未匹配路径、限流窗口恢复及限访过期。Redis 规则读取异常时业务请求返回 503。多实例实际转发和冷启动按[第 3 批验收](../design/admin-console-acceptance.md#第-3-批网关管理)逐项记录。回退旧 Gateway 前关闭对外管理入口，防止混用不同授权行为。

## 部署验证

- 在 Nacos 核对 IAM 和 Gateway 实例健康，确认网关路由指向已注册的目标服务。
- 通过 `/iam/**` 验证登录和鉴权，核对业务路由和接口文档聚合。
- 业务后端引入 `com.kitaha:aha-platform-iam-api` 后，通过 Feign 验证 IAM 调用。内部管理接口的访问约束见 [IAM 使用说明](../../aha-platform-iam/README.md)。
