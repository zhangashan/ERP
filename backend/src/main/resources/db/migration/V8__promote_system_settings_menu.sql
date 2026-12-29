-- Promote system settings to a top-level page immediately after system management.
-- Preserve menu id 54, its permissions, child button permissions and role assignments.
START TRANSACTION;

SET @system_sort = (SELECT `sort` FROM `sys_menus` WHERE `id` = 5 AND `path` = '/system');
SET @settings_id = (SELECT `id` FROM `sys_menus` WHERE `path` = '/system/settings' AND `type` = 2 ORDER BY `id` LIMIT 1);

-- Shift later top-level menus only while the settings page has not yet been promoted.
UPDATE `sys_menus`
SET `sort` = `sort` + 1
WHERE `parent_id` IS NULL
  AND @system_sort IS NOT NULL
  AND @settings_id IS NOT NULL
  AND `sort` > @system_sort
  AND `id` <> @settings_id
  AND EXISTS (
    SELECT 1 FROM (
      SELECT `id` FROM `sys_menus`
      WHERE `id` = @settings_id AND `parent_id` IS NOT NULL
    ) AS `pending_settings`
  );

UPDATE `sys_menus`
SET `parent_id` = NULL,
    `type` = 2,
    `sort` = @system_sort + 1,
    `icon` = CASE WHEN `icon` IS NULL OR `icon` = '' THEN 'Setting' ELSE `icon` END
WHERE `id` = @settings_id
  AND @system_sort IS NOT NULL;

COMMIT;
