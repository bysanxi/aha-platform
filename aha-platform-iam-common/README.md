# IAM 共享协议

`com.kitaha:aha-platform-iam-common` 定义 IAM 服务端与调用方共用的 Java 业务接口、请求、返回值和参数校验规则。

- [UserAccountApi](src/main/java/com/kitaha/platform/iam/contract/account/UserAccountApi.java) 定义账户查询、注册、密码重置和短信登录。
- [OAuthClientApi](src/main/java/com/kitaha/platform/iam/contract/oauth/OAuthClientApi.java) 定义 OAuth 客户端登记、查询、绑定、密钥轮换、停用和撤销。
- [UserApi](src/main/java/com/kitaha/platform/iam/contract/user/UserApi.java) 定义按 ID 查询用户、按一组 ID 批查用户和分页查询。单查、批查和分页记录共用 `UserInfoResp`，批查结果以 `Long` 型用户 ID 为键。
- [UserPageReq](src/main/java/com/kitaha/platform/iam/contract/user/UserPageReq.java) 是 `POST /users/page` 的共享请求，支持用户名、昵称、邮箱、性别编码、组织、手机号和状态筛选，以及 `current`、`size`、`column`、`asc` 分页排序参数。

业务代码可以直接注入上述业务接口。使用 HTTP 调用时，在应用的启动模块引入 `com.kitaha:aha-platform-iam-api` 并注册对应的 Feign 客户端。IAM Controller 和 Feign 客户端各自声明 HTTP 映射。

登录响应 [LoginResp](src/main/java/com/kitaha/platform/iam/contract/account/LoginResp.java) 与 `UserAccountApi` 同在 `com.kitaha.platform.iam.contract.account` 包。

嵌套 DTO 从其声明接口导入，例如 `com.kitaha.platform.iam.contract.account.UserAccountApi.Lookup` 和 `com.kitaha.platform.iam.contract.oauth.OAuthClientApi.Registration`。

用户分页请求使用 `com.kitaha.platform.iam.contract.user.UserPageReq`，默认查询第 1 页、每页 10 条。可以通过 `size` 指定每页条数。

用户查询的 `UserInfoResp` 和分页返回类型 `UserPage` 都位于 `com.kitaha.platform.iam.contract.user`。使用 `UserPage` 的 `getRecords()`、`getTotal()` 等方法读取分页数据。字段回显可使用 `@Remote(beanClass = UserApi.class)` 或 `@Remote(beanClass = UserFeign.class)`。注册 `UserFeign` 后，客户端模块会自动提供对应的 `LoadService`。
