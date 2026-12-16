-- 存量 pc-web 菜单升级。只迁移路径、权限码和旧组件标识均匹配的内置菜单。
UPDATE sys_resource
SET component = CONCAT('/et/', SUBSTRING(component, CHAR_LENGTH('/wemirr/') + 1))
WHERE client_id = 'pc-web' AND type = 'menu' AND deleted = 0
  AND (path, permission, component) IN (
    ('/sys/user', 'sys:user:page', '/wemirr/system/user/index'),
    ('/sys/org', 'sys:org:page', '/wemirr/system/org/index'),
    ('/system/role', 'sys:role:page', '/wemirr/system/auth/role/index'),
    ('/plat/menu', 'sys:menu:page', '/wemirr/platform/security/menu/index'),
    ('/plat/tenant/list', 'tenant:list', '/wemirr/platform/tenant/index'),
    ('/dev/gateway/route', 'dev:gateway:route', '/wemirr/develop/gateway/route/index'),
    ('/dev/gateway/limit', 'dev:gateway:limit', '/wemirr/develop/gateway/limit/index'),
    ('/dev/gateway/blacklist', 'dev:gateway:blacklist', '/wemirr/develop/gateway/blacklist/index'),
    ('/sys/monitor/login-log', 'monitor:log:login', '/wemirr/system/log/login-log'),
    ('/sys/monitor/opt-log', 'monitor:log:opt', '/wemirr/system/log/opt-log')
  );
