-- 清理 Task9.2 E2E smoke 产生的全部数据库数据（可重复执行，仅匹配固定测试 ID / 测试账号）
DELETE FROM sys_role_menu WHERE role_id = 19801;
DELETE FROM sys_user_role WHERE user_id = 19801 OR role_id = 19801;
DELETE FROM sys_menu WHERE id BETWEEN 19800 AND 19899;
DELETE FROM sys_role WHERE id = 19801;
DELETE FROM sys_login_log WHERE username = 'e2e_smoke_admin' OR user_id = 19801;
DELETE FROM sys_oper_log WHERE username = 'e2e_smoke_admin' OR user_id = 19801;
DELETE FROM sys_user WHERE id = 19801;
DELETE FROM sys_dept WHERE id = 19801;