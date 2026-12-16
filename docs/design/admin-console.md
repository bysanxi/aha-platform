# Aha Platform 管理台设计

2026-12-16 · [管理台启动与构建](../../frontend/README.md) · [前端开发规范](../../rules/frontend/admin-console.md) · [四批交付与验收](admin-console-acceptance.md)

## 目标与现状

`aha-platform/frontend` 是唯一的管理台工程，随平台在同一仓库演进，前端单独构建和部署。不再建设独立的 `aha-platform-admin` 仓库。管理员通过这一入口管理用户身份、授权和网关规则，查询相关审计记录。

[管理台入口](../../frontend/src/main.ts) 使用 Vue 3、TypeScript、Vue Router 和 Vite，单独用 pnpm 安装和构建。界面沿用 et-idea 的工作区布局、主题和交互习惯，使用 Tailwind CSS 和 Lucide。通过统一的 Fetch 客户端访问网关，Vue 响应式状态维护当前登录和权限。

侧栏按身份与权限、网关、审计分组，共十个业务入口。另设[个人资料](../../frontend/src/views/Account.vue)和退出入口。Vben 参考应用及工作区已移除，历史行为可查 Git 或 `wemirr-platform-ui`。接口与权限以当前 IAM、Gateway 和初始化 SQL 为准。

不引入工作流、低代码、AI、仓储运输、代码生成、文件中心、消息中心、演示页面或主题配置面板。桌面设备交接、机器客户端凭据管理和第三方登录不在本次 Web 管理台范围内。

## 导航与资源映射

下表记录[初始化 SQL](../deployment/mysql/aha-platform.sql) 的十个业务入口。页面路径供浏览器导航，组件标识用于解析视图，权限码用于核对授权。三者独立维护。表中顺序是建议分组，实际显示受 IAM 返回的目录、顺序和可见范围约束。

| 分组 | 页面 | 页面路径 | 组件标识 | 页面权限码 |
| --- | --- | --- | --- | --- |
| 身份与权限 | 用户管理 | `/sys/user` | `/et/system/user/index` | `sys:user:page` |
| 身份与权限 | 机构管理 | `/sys/org` | `/et/system/org/index` | `sys:org:page` |
| 身份与权限 | 角色管理 | `/system/role` | `/et/system/auth/role/index` | `sys:role:page` |
| 身份与权限 | 菜单管理 | `/plat/menu` | `/et/platform/security/menu/index` | `sys:menu:page` |
| 身份与权限 | 租户中心 | `/plat/tenant/list` | `/et/platform/tenant/index` | `tenant:list` |
| 网关 | 网关路由 | `/dev/gateway/route` | `/et/develop/gateway/route/index` | `dev:gateway:route` |
| 网关 | 限流规则 | `/dev/gateway/limit` | `/et/develop/gateway/limit/index` | `dev:gateway:limit` |
| 网关 | 限访名单 | `/dev/gateway/blacklist` | `/et/develop/gateway/blacklist/index` | `dev:gateway:blacklist` |
| 审计 | 登录日志 | `/sys/monitor/login-log` | `/et/system/log/login-log` | `monitor:log:login` |
| 审计 | 操作日志 | `/sys/monitor/opt-log` | `/et/system/log/opt-log` | `monitor:log:opt` |

移动 Vue 文件时保留组件标识，通过显式注册表解析本地懒加载组件。目录只组织导航，不能据此授予子页权限。无法解析的标识记录可定位的配置错误，不执行服务端返回的任意模块路径。精简目录时同步核对已有环境的资源层次和角色关联，不能仅改新装库的 SQL。

登录后优先返回已授权的站内目标，否则进入首个可访问页面。没有业务菜单的用户仍可查看个人资料和退出。已知页面无权限显示 403，未知地址显示 404。账户入口包含个人资料、修改密码、浅色与深色外观、退出登录。

## 浏览器与服务的边界

浏览器使用同源 `/api`。开发代理和部署代理仅移除这一层前缀，保留 `/iam` 或 `/gateway`。下文列出到达 Gateway 时的路径。服务端负责认证、租户隔离、数据范围和操作授权。

### Web 登录与退出

1. [轻量管理台](../../frontend/src/auth/session.ts) 向 `POST /iam/token/login` 提交租户编码、用户名、密码、登录类型 `password` 和公开客户端 ID `aha-admin-web`。登录令牌存在当前标签页的 `sessionStorage`，菜单和用户信息仅保留在内存。登录请求通过 `webLogin` 传递私密操作证明与可选的当前凭据。使用[统一会话登记](unified-login-sessions.md)，管理台与 Aha Stock 共用主体额度，分域管理。管理台仍使用标签页级存储，不引入桌面续期。
2. [PasswordLoginService](../../aha-platform-iam/src/main/java/com/kitaha/platform/iam/auth/service/PasswordLoginService.java) 只对显式声明认证方法 `none`、仅允许 `password` 且无注册密钥的客户端接受不带密钥的登录。保留客户端状态、有效期、账号密码和租户校验。et-idea 原有调用方式不变。机器授权仍使用独立凭据。见[注册与发布顺序](../deployment/configuration.md#轻量管理台联调)。
3. 登录成功后读取 `GET /iam/token/userinfo`、`GET /iam/token/func_permissions` 和 `GET /iam/resources/router?status=true`。三者属于同一次登录，初始化失败不开放受保护页面。刷新重建授权信息，退出或切换账号后丢弃旧请求的迟到响应。
4. 使用 `DELETE /iam/token/logout` 退出当前会话。清理本地登录态、菜单、路由及用户缓存。服务端退出结果不明时明确提示。普通 Web 暂无已核实的自动续期流程，禁止调用桌面续期或通用模板刷新接口。

### IAM 管理

- 用户列表通过 `POST /iam/users/page` 查询，结合 `GET /iam/org/trees` 过滤机构。区分重置他人密码与本人改密，分别使用 `PUT /iam/users/{id}/reset-password`、`PUT /iam/token/change_password`。资料修改使用 `PUT /iam/token/change_info` 更新昵称和简介，随后通过 `GET /iam/token/userinfo` 核对最新资料并刷新侧栏。本人改密成功后清除本地登录态，跳转登录页。
- 授权树来自 `GET /iam/resources/trees`，与导航树用途不同。角色回显合并 `menuIdList` 和 `buttonIdList`，按[角色授权交互](../../frontend/src/views/RoleDialog.vue) 独立勾选，提交 `resIdList`。分配资源接口后缀是 `assign-resources`，权限码为 `sys:role:assign-resource`，不要按 URL 推导权限。
- 租户初始化前使用 `GET /iam/tenants/{id}/init-status` 核对根机构、用户、关联默认角色的管理员、默认角色和授权数量。已有根机构、用户或默认角色时禁止重复提交。确认目标后调用 `PUT /iam/tenants/{id}/init-sql-script`。两者均检查 `tenant:init-script`。超时后重新打开窗口查询结果。初始化由共享锁和租户行锁串行化。
- IAM 通过 [IamPermissions](../../aha-platform-iam/src/main/java/com/kitaha/platform/iam/auth/service/IamPermissions.java) 从数据库查询当前角色和功能权限。用户列表和写操作按当前数据范围校验。资源变更后重新加载导航，其他在线用户刷新后更新页面按钮，已撤回的操作在下一次 IAM 权限校验时即被拒绝。其他服务仍需分别核验自己的授权来源。
- 审计只提供查询，保留 `GET /iam/login_logs` 和 `GET /iam/opt-logs` 的实际命名。[登录日志和操作日志](../../frontend/src/views/Audit.vue)各自校验权限和租户，按时间与编号倒序分页。登录日志可按账号、昵称、平台查询，操作日志可按请求方法、结果、平台查询。界面按浏览器时区展示时间。新操作记录不保存令牌、请求地址、原始请求、原始响应和异常文本，查询历史记录也排除这些字段。网关拦截内部日志写入路径。不得向浏览器开放 OAuth 客户端管理或设备交接契约。

### 网关管理

| 资源 | 当前接口 | 交付前要验证的行为 |
| --- | --- | --- |
| 路由 | `/gateway/rules/routes`，GET 查询、POST 保存、PATCH `/{id}/{status}` 上下线、DELETE `/{id}` 删除 | 仅 Redis 动态路由模式提供此 Controller。初始路由只读。保存配置、发布、实际可达分开验证，服务发现短时缺失不得触发下线 |
| 限流 | `/gateway/rules/limits`，GET 查询、POST 新增、PUT `/{id}` 更新、DELETE `/{id}` 删除 | 核对匹配范围、计数口径、超限和解除后的真实请求结果，区分管理规则与静态路由自带的限流器 |
| 限访 | `/gateway/rules/blacklist`，GET 查询、POST 新增或更新、DELETE `/{id}` 删除 | 查询返回列表。核对 IP、方法、路径、有效时间和启停条件，以及不匹配请求不受影响 |

管理接口由 WebFlux 处理。Gateway 使用当前 Bearer 令牌向 IAM 查询功能权限，读操作校验对应页面权限，写操作还需同名 `:write` 按钮权限。服务发现查询使用路由页权限。未登录、权限不足、依赖异常分别返回 401、403、503。前端按 IAM 菜单和权限显示入口，管理接口未开放或缺少新版响应标记时隐藏写操作。

路由草稿和 Redis 已发布定义分开保存，发布状态读取已发布定义，注册情况读取当前节点的服务发现结果。初始路由只读。动态路由仅支持注册服务的 `lb://` 目标、一个 Path 条件和可选的 StripPrefix。编辑和删除前须下线。前端分别提示保存、发布和实际转发的核对方式。

业务请求在路径改写前先检查限访，再检查限流。按入口路径、HTTP 方法、启用状态和有效期匹配，开始时刻包含在内，结束时刻不包含，可单独设置一端。IP 使用网关直接连接的对端地址。每条限流规则按全局或 IP 分开计数，首个请求开启 60 秒 Redis 固定窗口，达到阈值仍通过，超出返回 429。选择自动限访时，窗口内首次超限的来源会被加入同路径、同方法的限访名单 1 小时，后续命中返回 403。累计命中数和窗口计数分开。停用、删除或改动限流规则不撤销已经生成的限访记录。部署及验证见[网关管理联调](../deployment/configuration.md#网关管理联调)。

## 工程收敛

`frontend/src` 下由 `main.ts` 注册路由，`App.vue` 负责布局和导航，`auth` 管理会话与页面授权，`api` 封装接口，`views` 存放页面与复用组件，`style.css` 管理主题和基础样式。只提取已有复用场景，不建设通用 CRUD 平台或跨仓 UI 包。

在现有 `frontend` 内按[四批验收计划](admin-console-acceptance.md)和[逐页清理规则](../../rules/frontend/admin-console.md#逐页迁移与清理)迁移。默认开发、构建和预览均指向 `frontend/src`。最后核对全部业务入口、构建产物、部署路径和上游归属后切换生产，保留 [MIT 许可与上游信息](../../frontend/README.md#来源与许可)。
