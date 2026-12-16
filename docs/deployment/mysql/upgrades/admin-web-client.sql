-- Existing Aha Platform databases only. Never overwrite an existing client.
SET NAMES utf8mb4;

INSERT INTO sys_registered_client
    (client_id, client_name, client_authentication_methods, grant_types, scopes, token_settings)
SELECT 'aha-admin-web', 'Aha Platform 管理台', 'none', 'password', '', '{}'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_registered_client WHERE client_id = 'aha-admin-web'
);

SELECT client_id, client_authentication_methods, grant_types,
       client_secret IS NULL AS no_secret, status + 0 AS enabled, deleted + 0 AS deleted
FROM sys_registered_client
WHERE client_id = 'aha-admin-web';
