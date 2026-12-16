-- 网关管理写权限。先升级全部 Gateway 实例，再串行执行本脚本。
START TRANSACTION;

INSERT INTO sys_resource
    (client_id, title, permission, parent_id, path, sequence, type, status, visible, deleted)
SELECT p.client_id, CASE p.permission
        WHEN 'dev:gateway:route' THEN '维护路由'
        WHEN 'dev:gateway:limit' THEN '维护限流'
        WHEN 'dev:gateway:blacklist' THEN '维护限访'
    END, CONCAT(p.permission, ':write'), p.id, '', 1, 'button', 1, 1, 0
FROM sys_resource p
LEFT JOIN sys_resource w ON w.client_id = p.client_id AND w.permission = CONCAT(p.permission, ':write')
WHERE p.client_id = 'pc-web' AND p.type = 'menu' AND p.deleted = 0 AND p.status = 1
  AND p.permission IN ('dev:gateway:route', 'dev:gateway:limit', 'dev:gateway:blacklist')
  AND w.id IS NULL;

INSERT INTO sys_role_res (role_id, res_id, deleted, create_time)
SELECT DISTINCT r.id, w.id, 0, CURRENT_TIMESTAMP
FROM sys_role r
JOIN sys_role_res g ON g.role_id = r.id AND g.deleted = 0
JOIN sys_resource p ON p.id = g.res_id AND p.deleted = 0 AND p.status = 1
JOIN sys_resource w ON w.parent_id = p.id AND w.client_id = p.client_id
    AND w.permission = CONCAT(p.permission, ':write') AND w.type = 'button' AND w.deleted = 0 AND w.status = 1
LEFT JOIN sys_role_res old_grant ON old_grant.role_id = r.id AND old_grant.res_id = w.id
WHERE r.tenant_id = 1 AND r.code = 'PLATFORM-ADMIN' AND r.super = 1 AND r.status = 1
  AND p.client_id = 'pc-web' AND p.type = 'menu'
  AND p.permission IN ('dev:gateway:route', 'dev:gateway:limit', 'dev:gateway:blacklist')
  AND old_grant.id IS NULL;

COMMIT;
