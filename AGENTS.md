# Aha Platform 项目规则索引

本文件是 Codex、Cursor 等编码工具在本仓库的共同入口。提出方案、修改或评审代码前，按目标路径和任务内容打开对应的规则正文。跨模块任务合并读取命中的规则。系统、开发者和用户的显式指令优先于仓库规则。

## 按任务加读

- 本地后端服务统一通过 IntelliJ IDEA MCP 控制。启动、停止、重启和查看运行状态前，先核对当前项目和运行配置，按[后端服务控制规范](rules/general/aha-platform-multi-instance.md#本地后端服务控制)执行。

- 管理台唯一工程位于 `frontend/`。设计、开发或评审前先读[前端项目入口](frontend/AGENTS.md)、[管理台开发规范](rules/frontend/admin-console.md)和[管理台设计](docs/design/admin-console.md)。按[四批交付与验收](docs/design/admin-console-acceptance.md)核对本次影响。

- 新增或修改内部 HTTP 接口、共享 API、Feign 客户端、Controller 映射或相关契约测试前，先读[内部服务 API 与 Feign 接口开发规范](rules/general/aha-platform-internal-api.md)。

- 平台服务与框架默认按多实例部署。开发、修改或评审后端代码、配置及部署方案前，先读[平台多实例开发规范](rules/general/aha-platform-multi-instance.md)。按变更影响选择验证场景，部署时核对[多实例部署与验收](docs/deployment/configuration.md#多实例部署与验收)。

- 涉及用户登录、安装身份、会话额度、续期、权限失效或设备撤销时，先读[用户认证、设备身份与登录会话总体设计](docs/design/user-authentication-and-device-sessions.md)。当前实现见[设备会话 v2](docs/design/device-session-v2-contract.md)，目标方案及待评审决策见[平台统一登录会话设计](docs/design/unified-login-sessions.md)。

- 新增、移动或重命名 Maven 模块、框架组件、Java 包、服务或 Feign 契约，或修改引用这些名称的 POM、Spring 配置、MyBatis 映射、网关路由及 Nacos 配置时，先读[项目命名规则](rules/general/aha-platform-naming.md)。

## 文档分层

- 根 `AGENTS.md` 维护任务范围和阅读入口，长期适用的规则正文放在 `rules/`，每条规则只维护一份。
- 根 [README](README.md) 提供项目概览、启动和部署入口。各模块的 README 说明本模块的用途和用法。
- 跨模块设计与方案放在 `docs/design/`，部署与运维文档放在 `docs/deployment/`。
