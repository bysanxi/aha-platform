# Aha Platform

English · [简体中文](README.zh-CN.md)

Aha Platform (`aha-platform`) is a shared multi-tenant Java backend and administration console. It provides centralized sign-in, tenant data isolation, team and organization management, role-based authorization, and audit logs for sign-ins and user actions. The project uses the `kitaha.com` domain.

## Core capabilities

- **Tenant isolation.** Each team is provisioned as a tenant with an organization, an administrator, and default roles. Tenants share a database, and IAM uses `tenant_id` to isolate users, organizations, roles, and audit records.
- **Identity and access management.** Users sign in with an account and password. Administrators manage members and roles, grant access to menus and actions, and define each role's data access scope.
- **Service integration.** The gateway routes requests to IAM and provides rate limiting and route management. Business services can reuse framework components and look up IAM users through Feign.

## Modules

- `aha-platform-iam` provides authentication, tenant administration, and access management.
- [`aha-platform-iam-common`](aha-platform-iam-common/README.md) defines the shared HTTP contracts and data types for user queries, accounts, OAuth clients and device sessions.
- `aha-platform-gateway` is the shared entry point and forwards `/iam/**` requests to IAM.
- `aha-platform-framework` provides shared core, web, MyBatis-Plus, Redis, security, and Feign components.
- `aha-platform-feign` groups Feign clients and currently contains `aha-platform-iam-api`.
- `aha-platform-dependencies` centralizes dependency versions and Maven build configuration.
- `frontend` contains the Vue 3 administration console for Aha Platform.

## Development and deployment

The project uses JDK 21, Maven, Spring Boot 4.0.3, and Spring Cloud 2025.1.3. Docker Compose starts MySQL, Redis, and Nacos for local development.

The following guides are in Chinese.

- [Project overview](docs/design/project-overview.md)
- [IAM API and usage](aha-platform-iam/README.md)
- [Local setup](docs/deployment/local-setup.md)
- [Frontend setup and build](frontend/README.md)
- [Admin console design](docs/design/admin-console.md) · [Frontend guidelines](rules/frontend/admin-console.md) · [Delivery and acceptance](docs/design/admin-console-acceptance.md)
- [Deployment configuration](docs/deployment/configuration.md)
- [Internal HTTP API and Feign guidelines](rules/general/aha-platform-internal-api.md)
- [Multi-instance development guidelines](rules/general/aha-platform-multi-instance.md)

## Origin and licensing

The Aha Platform backend is based on commit `0618bbd5` on the Wemirr Platform `v4-dev` branch and retains the Apache License 2.0. Thanks to the upstream authors and contributors. The frontend derives from Wemirr Platform UI and retains its MIT license. [Wemirr Platform](https://github.com/battcn/wemirr-platform) · [Baseline commit](https://github.com/battcn/wemirr-platform/commit/0618bbd51e65bafb293282af497ab9e4a1c64564) · [Backend license](LICENSE) · [Frontend source and license](frontend/README.md#来源与许可)

Upstream copyright notice: `Copyright [2023] [WEMIRR-PLATFORM]`.
