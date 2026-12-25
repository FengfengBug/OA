-- Task9.2 前端 E2E smoke 专用临时种子（仅本地测试环境使用，测试结束后由 smoke-cleanup.sql 清理）
-- 账号：e2e_smoke_admin / DashE2e#2026
-- 用途：不依赖尚未落地的生产种子（Task10.2），提供登录、动态菜单、看板权限（空数据态）与设计系统页面。

INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted, remark)
VALUES (19801, 0, '0', 'E2E 冒烟测试部', 'E2E_SMOKE_DEPT', 99, 1, 0, 'Task9.2 E2E smoke temporary dept');

INSERT INTO sys_user (id, username, password, real_name, nickname, dept_id, status, deleted, remark)
VALUES (19801, 'e2e_smoke_admin', '$2a$10$52Dlvjo85HRsAXPQQ9.EOu88OOThnN1QkS3kWppARrYMgBj6zQC7C',
        'E2E 冒烟管理员', '冒烟管理员', 19801, 1, 0, 'Task9.2 E2E smoke temporary user');

INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted, remark)
VALUES (19801, 'E2E 冒烟管理员', 'E2E_SMOKE_ADMIN', 4, 99, 1, 0, 'Task9.2 E2E smoke temporary role');

INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, redirect, permission, icon, sort_order, visible, status, deleted)
VALUES
  (19800, 0, '工作台', 'M', '/workspace', NULL, '/dashboard', NULL, 'FolderTree', 90, 1, 1, 0),
  (19801, 19800, '数据看板', 'C', '/dashboard', 'dashboard/index', NULL, NULL, 'LayoutDashboard', 1, 1, 1, 0),
  (19802, 19801, '查看看板指标', 'F', NULL, NULL, NULL, 'dashboard:metrics:view', NULL, 1, 1, 1, 0),
  (19803, 19800, '设计系统', 'C', '/design-system', 'design-system/index', NULL, NULL, 'Palette', 2, 1, 1, 0);

INSERT INTO sys_role_menu (role_id, menu_id)
VALUES (19801, 19800), (19801, 19801), (19801, 19802), (19801, 19803);

INSERT INTO sys_user_role (user_id, role_id)
VALUES (19801, 19801);