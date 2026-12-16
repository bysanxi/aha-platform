# Aha Platform 管理台

`aha-platform/frontend` 是平台唯一的管理台工程，入口为 `src/main.ts`。已接入登录、权限加载、用户、机构、角色、菜单、租户、网关路由、限流规则、限访名单、登录日志、操作日志、个人资料编辑、修改密码和退出。

- [管理台设计与十项菜单映射](../docs/design/admin-console.md)
- [开发规范与 UI 对标](../rules/frontend/admin-console.md)
- [四批交付与验收](../docs/design/admin-console-acceptance.md)

## 本地开发

使用 Node.js 22.12 或以上版本，以及项目锁定的 pnpm 10.22.0。先按[后端本地启动指南](../docs/deployment/local-setup.md)启动 IAM 和 Gateway，再从仓库根目录执行以下命令。

```sh
cd frontend
pnpm install --frozen-lockfile
pnpm run dev
```

打开 [轻量管理台](http://127.0.0.1:5667/)。新库使用最新初始化 SQL。已有数据库先按[升级说明](../docs/deployment/configuration.md#轻量管理台联调)核对菜单组件标识和 IAM 客户端注册。仍使用 `/wemirr/` 的内置菜单需执行[菜单迁移脚本](../docs/deployment/mysql/upgrades/admin-menu-components.sql)。登录使用租户编码、用户名、密码，不需要配置浏览器密钥。

## 语言与外观

登录页右上角、侧栏底部及个人资料的「外观」区均可切换简体中文和英文，主题可选浅色、深色或跟随系统。首次访问沿用 et-idea 的英文与深色默认值。管理台独立保存 `aha.locale`、`aha.theme` 偏好。请求头 `Accept-Language` 使用当前语言，用户资料、机构名称等业务数据保留原文。

界面文案由 [Vue I18n](src/i18n/index.ts) 管理，修改时同步维护[中文词典](src/locales/zh-CN.json)与[英文词典](src/locales/en.json)的键及插值参数。英文使用本地 Inter 的 400、500、600 字重，中文按系统字体栈回退。字体文件与 [SIL Open Font License](public/fonts/inter/LICENSE) 随静态产物发布。

## 构建

以下命令均从 `frontend` 执行。

```sh
pnpm run lint
pnpm run test
pnpm run build
```

构建包含 `pnpm run check` 类型检查，产物为 `frontend/dist/`。发布前核对[管理台部署](../docs/deployment/configuration.md#管理台部署)与 [Web 登录协议](../docs/design/admin-console.md#web-登录与退出)。租户初始化前会读取 `/iam/tenants/{id}/init-status`。请先升级全部 IAM 实例，避免部分节点沿用登录时的权限或缺少初始化状态接口。

网关三个页面按 IAM 菜单和权限显示。已有库按[网关管理联调](../docs/deployment/configuration.md#网关管理联调)升级全部 Gateway 实例后，再执行[维护权限脚本](../docs/deployment/mysql/upgrades/gateway-management-permissions.sql)。本地后端服务统一通过 [IDEA MCP](../rules/general/aha-platform-multi-instance.md#本地后端服务控制) 控制。

## 来源与许可

基于 Wemirr Platform UI 的 `v4-dev` 分支提交 `5bb802df0350dd244e14fe025adfa3777240d910`，基于 Vue Vben Admin，沿用 MIT 许可证。[Wemirr Platform UI](https://gitee.com/battcn/wemirr-platform-ui/tree/v4-dev) · [Vue Vben Admin](https://github.com/vbenjs/vue-vben-admin) · [MIT 许可证](LICENSE)

上游资源包括[开发文档](https://docs.battcn.com)、[上游演示](https://cloud.battcn.com/)、QQ群 789517089 和微信 battcn2022。

