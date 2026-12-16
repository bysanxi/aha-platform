# 内部服务 API 与 Feign 接口开发规范

2026-12-16 · [项目入口](../../AGENTS.md) · [项目命名](aha-platform-naming.md) · [多实例开发](aha-platform-multi-instance.md)

适用于平台服务通过 Spring MVC 提供、由 OpenFeign 调用的共享 HTTP 接口。新增方法先在目标服务的公共 API 中定义一次契约，再由 Controller 实现、Feign 继承。仅供浏览器或桌面直接访问的接口保留在服务端。

## 代码归属

| 位置 | 应当维护的内容 |
| --- | --- |
| 公共契约模块，如 `aha-platform-iam-common` | `*Api`、共享路径常量、方法级 HTTP 映射、参数绑定、请求响应类型、约束与接口说明。通过 `spring-web` 使用注解，保持与 OpenFeign 及服务端实现解耦 |
| Feign 模块，如 `aha-platform-feign/aha-platform-iam-api` | `@FeignClient` 的服务名、上下文标识、路径前缀、调用配置及错误策略。继承公共 API，无需重新声明方法 |
| 服务模块，如 `aha-platform-iam` | `@RestController` 实现 API。方法用 `@Override`，保留服务鉴权、用户权限、日志、业务委派、响应头及异常处理 |

服务端不依赖带有 `@FeignClient` 的接口。共享 API 不标注类级 `@RequestMapping`。Feign 的服务注册名按[命名规范](aha-platform-naming.md)引用。网关外部前缀与服务内部路径分开维护。

## 如何定义路径

优先使用公共前缀。以设备会话为例，在 [DeviceSessionApi](../../aha-platform-iam-common/src/main/java/com/kitaha/platform/iam/contract/session/DeviceSessionApi.java) 上定义 `String PATH = "/internal/device-sessions"`，方法声明如下。

```java
@PostMapping("/challenge")
Challenge challenge();

@PostMapping("/prepare")
Reply prepare(@RequestBody Request request);
```

[Controller](../../aha-platform-iam/src/main/java/com/kitaha/platform/iam/auth/controller/DeviceExchangeController.java) 在类上使用 `@RequestMapping(DeviceSessionApi.PATH)`。[Feign](../../aha-platform-feign/aha-platform-iam-api/src/main/java/com/kitaha/platform/iam/feign/DeviceSessionFeign.java) 在 `@FeignClient` 中使用 `path = DeviceSessionApi.PATH`。两个入口的实际路径都只拼接一次前缀。

| IAM 契约 | 方法数 | 前缀处理 |
| --- | ---: | --- |
| `DeviceSessionApi` | 5 | Controller 与 Feign 引用 `PATH`，五个方法声明相对路径 |
| `UserApi` | 3 | 双方引用 `/users` 前缀。保留用户可见范围、分页权限和 Feign 的 `dismiss404` |
| `UserAccountApi` | 4 | 同时覆盖 `/users` 和 `/token`，直接在 API 方法上声明完整路径，双方不再指定前缀 |
| `OAuthClientApi` | 6 | 注册方法直接映射到 `PATH`，其余方法使用 `PATH + "/…"`。当前 Feign 对空相对路径会补斜杠，完整映射可保留原注册路径 `/internal/oauth2/clients` |

路径变量、查询参数、请求头使用明确的外部名称。请求体在 API 参数上写 `@RequestBody`，需要级联校验时一并写 `@Valid`，约束放在共享类型上。保留参数是否必填、默认值、内容类型及返回语义。接口说明和共享的 `@Operation` 跟随契约，服务端专属注解留在实现中。

## 鉴权边界

- 账户、OAuth 客户端管理和设备交接的 Feign 使用服务凭据配置。各 Controller 校验 Same-Token 后才调用业务服务。用户查询沿用用户权限和可见性检查。共享映射不改变任何入口的身份要求。
- 检查 Gateway 对内部路径的拦截范围。账户接口含不以 `/internal` 开头的受保护路径，不能仅按前缀判断可见性。
- 桌面外部续期 `POST /token/device/refresh` 由 `DeviceTokenController` 单独处理，不加入设备内部 API。保留 `@SaIgnore`、DPoP 证明处理、禁止缓存和请求解析错误响应。修改一类入口时验证另一类入口不受影响。

## 提交前验证

1. 用独立维护的预期路径检查 Spring MVC 注册结果和 Feign 实际请求。解析 `SpringMvcContract` 时计入 `@FeignClient.path`。覆盖根路径、尾斜杠、变量替换和请求体。避免双方同时改错路径仍通过测试。
2. 使用 MockMvc 验证参数解析、无效参数、服务凭据拒绝、权限和异常响应。使用模拟传输验证 Feign 请求，不向实际账号、生产服务提交写入。
3. 联合构建公共模块、Feign 与服务端，运行 [IamHttpContractTest](../../aha-platform-iam/src/test/java/com/kitaha/platform/iam/auth/IamHttpContractTest.java)、[UserPagingContractTest](../../aha-platform-iam/src/test/java/com/kitaha/platform/iam/system/UserPagingContractTest.java)、用户远程查询和 Gateway 内部路径测试。涉及设备协议时再执行[隔离回归](../../docs/deployment/configuration.md#平台隔离回归记录)。
4. 共享契约与 Feign 制品必须配套升级，确认调用方运行时解析到匹配版本。尤其不能将缺少映射的旧公共接口与仅继承契约的新客户端混装。外部 HTTP 合同不变时，服务端与调用方可分别按组更新。
