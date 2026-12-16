# 管理台开发入口

本目录是 Aha Platform 唯一的管理台工程。先读[仓库规则索引](../AGENTS.md)、[管理台开发规范](../rules/frontend/admin-console.md)、[管理台设计](../docs/design/admin-console.md)和[四批交付与验收](../docs/design/admin-console-acceptance.md)。

- 从 `src/main.ts` 和 `src/App.vue` 了解路由与布局。页面及交互组件在 `src/views/`，主题与通用样式在 `src/style.css`，对照 et-idea 检查桌面、窄屏和明暗主题。
- 先核对 IAM 或 Gateway 的接口、DTO、初始化 SQL 和权限码。菜单注册见 `src/auth/access.ts`，登录、资料与授权请求见 `src/auth/session.ts`，接口与响应处理见 `src/api/`。后端仍须校验权限和租户边界。
- 开始前查看 `git status --short`，保留已有工作。只改相关文件，不自动提交。旧实现按[逐页清理规则](../rules/frontend/admin-console.md#逐页迁移与清理)查阅 Git 历史。
- 按 [README](README.md) 在本目录安装和启动。改动后运行 `pnpm run lint`、`pnpm run test` 和 `pnpm run build`，按验收场景核对实际页面，分别记录通过项和待验项。后端启停统一使用 IDEA MCP。
