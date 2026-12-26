-- Task10.2 演示环境基础数据：部门、用户、角色、菜单/按钮权限与授权
-- 统一演示密码：OaDemo@2026（仅存 BCrypt 哈希，明文仅记录在 docs/DEPLOY.md 中供本地演示登录）
-- 固定 ID 段：部门 101-106 / 用户 201-211 / 角色 301-305 / 菜单 1001-1199，避开 E2E 的 19800-19899
-- 说明：本脚本只负责静态基础数据；流程定义、动态表单、业务单据与协同模块演示数据由 scripts/demo-seed.ps1 调用真实 HTTP API 生成

SET NAMES utf8mb4;

-- 1) 演示组织：根公司 + 5 个一级部门（leader_user_id 在用户插入后通过 UPDATE 绑定，避免顺序依赖）
INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, leader_user_id, sort_order, phone, email, status, deleted, remark)
VALUES
  (101, 0,   '0',     '星河科技有限公司',   'HQ',        NULL, 1, '027-88880000', 'hq@oa.demo',        1, 0, '演示组织根节点'),
  (102, 101, '0,101', '总经办',             'GM_OFFICE', NULL, 1, '027-88880001', 'gm@oa.demo',        1, 0, '总经理办公部门'),
  (103, 101, '0,101', '产品研发部',         'RD',        NULL, 2, '027-88880002', 'rd@oa.demo',        1, 0, '产品与研发团队'),
  (104, 101, '0,101', '市场运营部',         'MARKETING', NULL, 3, '027-88880003', 'mkt@oa.demo',       1, 0, '市场与品牌运营团队'),
  (105, 101, '0,101', '财务部',             'FINANCE',   NULL, 4, '027-88880004', 'finance@oa.demo',   1, 0, '财务与预算管理团队'),
  (106, 101, '0,101', '人力资源与行政部',   'HR_ADMIN',  NULL, 5, '027-88880005', 'hr@oa.demo',        1, 0, '人力、行政与协同事务团队');

-- 2) 演示用户：所有账号共用演示密码 OaDemo@2026（BCrypt 哈希由 Spring Security BCryptPasswordEncoder 生成并校验）
INSERT INTO sys_user (id, username, password, real_name, nickname, job_title, dept_id, email, phone, status, deleted, remark)
VALUES
  (201, 'admin',         '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '系统管理员', '管理员',   '系统管理员',     102, 'admin@oa.demo',   '13800000201', 1, 0, '演示超级管理员，拥有全部菜单与按钮权限'),
  (202, 'manager_dev',   '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '林晓峰',     '林经理',   '产品研发部经理', 103, 'lxf@oa.demo',     '13800000202', 1, 0, '产品研发部负责人，演示部门审批'),
  (203, 'dev1',          '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '沈知行',     '知行',     '后端工程师',     103, 'szx@oa.demo',     '13800000203', 1, 0, '主演示员工：发起四类申请与协同操作'),
  (204, 'manager_mkt',   '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '周婉清',     '周经理',   '市场运营部经理', 104, 'zwq@oa.demo',     '13800000204', 1, 0, '市场运营部负责人，演示部门审批与驳回'),
  (205, 'finance1',      '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '陈思远',     '思远',     '财务专员',       105, 'csy@oa.demo',     '13800000205', 1, 0, '财务会签第 1 人'),
  (206, 'gm',            '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '赵启明',     '赵总',     '总经理',         102, 'zqm@oa.demo',     '13800000206', 1, 0, '总经理，演示 >3 天请假与大额采购/用印终审'),
  (207, 'hr_manager',    '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '孙雅婷',     '孙主管',   '人事行政主管',   106, 'syt@oa.demo',     '13800000207', 1, 0, '人力资源与行政部负责人，演示公告/会议室/考勤管理'),
  (208, 'finance2',      '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '许嘉宁',     '嘉宁',     '财务主管',       105, 'xjn@oa.demo',     '13800000208', 1, 0, '财务会签第 2 人'),
  (209, 'mkt1',          '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '顾南乔',     '南乔',     '市场策划',       104, 'gnq@oa.demo',     '13800000209', 1, 0, '市场运营部员工，演示驳回与待办'),
  (210, 'dev2',          '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '陆星野',     '星野',     '前端工程师',     103, 'lxy@oa.demo',     '13800000210', 1, 0, '产品研发部员工，演示 >3 天请假与大额流程'),
  (211, 'hr1',           '$2a$10$CF91i0Gcv0ljvVXI9XCbmulN7ofF4DnjlIf3QZZF0FDHjxgKDLX9K', '苏念慈',     '念慈',     '人事专员',       106, 'snc@oa.demo',     '13800000211', 1, 0, '人力资源与行政部员工');

UPDATE sys_dept SET leader_user_id = 206, updated_by = 201 WHERE id IN (101, 102);
UPDATE sys_dept SET leader_user_id = 202, updated_by = 201 WHERE id = 103;
UPDATE sys_dept SET leader_user_id = 204, updated_by = 201 WHERE id = 104;
UPDATE sys_dept SET leader_user_id = 205, updated_by = 201 WHERE id = 105;
UPDATE sys_dept SET leader_user_id = 207, updated_by = 201 WHERE id = 106;

-- 3) 角色：五个演示角色覆盖 本人 / 本部门及下级 / 全公司 三档数据范围
INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted, remark, created_by)
VALUES
  (301, '系统管理员', 'ADMIN',        4, 1, 1, 0, '全部菜单与按钮权限，负责系统管理与流程运维', 201),
  (302, '普通员工',   'EMPLOYEE',     1, 2, 1, 0, '仅本人数据；发起四类申请与日常协同', 201),
  (303, '部门主管',   'DEPT_MANAGER', 3, 3, 1, 0, '本部门及下级数据；部门审批与协同管理', 201),
  (304, '财务人员',   'FINANCE',      4, 4, 1, 0, '全公司数据；财务会签与报销审核', 201),
  (305, '总经理',     'GM',           4, 5, 1, 0, '全公司数据；大额与大天数申请终审', 201);

INSERT INTO sys_user_role (user_id, role_id)
VALUES
  (201, 301),
  (202, 303),
  (203, 302),
  (204, 303),
  (205, 304),
  (206, 305),
  (207, 303),
  (208, 304),
  (209, 302),
  (210, 302),
  (211, 302);

-- 4) 菜单与按钮权限：M 目录 / C 页面（组件键与 frontend/src/router/menuRegistry.ts 白名单一致）/ F 按钮
INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, redirect, permission, icon, sort_order, visible, status, deleted, remark, created_by)
VALUES
  -- 一级页面
  (1001, 0, '工作台',     'C', '/dashboard',     'dashboard/index',     NULL, NULL, 'LayoutDashboard', 1, 1, 1, 0, '审批/报销/考勤数据看板', 201),
  (1002, 0, '审批中心',   'C', '/approvals',     'approvals/index',     NULL, NULL, 'ClipboardCheck',  2, 1, 1, 0, '待办/已办/我发起/抄送我的', 201),
  (1003, 0, '发起申请',   'C', '/applications',  'applications/index',  NULL, NULL, 'Send',            3, 1, 1, 0, '请假/报销/采购/用印四类申请', 201),
  (1004, 0, '表单中心',   'C', '/forms',         'forms/index',         NULL, NULL, 'Layers3',         4, 1, 1, 0, '动态表单定义与预览实验室', 201),
  -- 协同办公目录
  (1005, 0,    '协同办公',     'M', '/collaboration', NULL,                 NULL, NULL, 'MessagesSquare', 5, 1, 1, 0, '公告/会议室/考勤年假/文件中心', 201),
  (1006, 1005, '公告中心',     'C', '/announcements', 'announcements/index', NULL, NULL, 'Megaphone',      1, 1, 1, 0, '公告阅读与管理', 201),
  (1007, 1005, '会议室预约',   'C', '/meetings',      'meetings/index',      NULL, NULL, 'CalendarClock',  2, 1, 1, 0, '会议室预约与房间管理', 201),
  (1008, 1005, '考勤与年假',   'C', '/attendance',    'attendance/index',    NULL, NULL, 'Clock3',         3, 1, 1, 0, '打卡/考勤管理/年假统计', 201),
  (1009, 1005, '文件中心',     'C', '/files',         'files/index',         NULL, NULL, 'FolderOpen',     4, 1, 1, 0, '文件上传下载与考勤 Excel', 201),
  -- 系统管理目录
  (1010, 0,    '系统管理',     'M', '/system',        NULL,                  NULL, NULL, 'Settings',       9, 1, 1, 0, '菜单与权限演示', 201),
  (1011, 1010, '权限与菜单',   'C', '/system/access', 'system/access/index', NULL, NULL, 'ShieldCheck',    1, 1, 1, 0, 'RBAC 菜单/权限浏览与按钮演示', 201),

  -- 工作台按钮
  (1101, 1001, '查看数据看板', 'F', NULL, NULL, NULL, 'dashboard:metrics:view', NULL, 1, 0, 1, 0, NULL, 201),

  -- 审批中心按钮（查询与自助操作）
  (1111, 1002, '查询待办',     'F', NULL, NULL, NULL, 'workflow:task:todo',         NULL, 1, 0, 1, 0, NULL, 201),
  (1112, 1002, '查询已办',     'F', NULL, NULL, NULL, 'workflow:task:done',         NULL, 2, 0, 1, 0, NULL, 201),
  (1113, 1002, '查询我发起的', 'F', NULL, NULL, NULL, 'workflow:instance:started',  NULL, 3, 0, 1, 0, NULL, 201),
  (1114, 1002, '查询抄送我的', 'F', NULL, NULL, NULL, 'workflow:instance:cc-list',  NULL, 4, 0, 1, 0, NULL, 201),
  -- 审批中心按钮（审批动作，仅审批角色拥有）
  (1115, 1002, '同意审批',     'F', NULL, NULL, NULL, 'workflow:task:approve',      NULL, 5, 0, 1, 0, NULL, 201),
  (1116, 1002, '驳回审批',     'F', NULL, NULL, NULL, 'workflow:task:reject',       NULL, 6, 0, 1, 0, NULL, 201),
  (1117, 1002, '转办审批',     'F', NULL, NULL, NULL, 'workflow:task:transfer',     NULL, 7, 0, 1, 0, NULL, 201),
  (1118, 1002, '加签审批',     'F', NULL, NULL, NULL, 'workflow:task:add-sign',     NULL, 8, 0, 1, 0, NULL, 201),
  (1119, 1002, '委派审批',     'F', NULL, NULL, NULL, 'workflow:task:delegate',     NULL, 9, 0, 1, 0, NULL, 201),
  (1120, 1002, '催办审批',     'F', NULL, NULL, NULL, 'workflow:task:urge',         NULL, 10, 0, 1, 0, NULL, 201),
  (1121, 1002, '启动流程',     'F', NULL, NULL, NULL, 'workflow:instance:start',    NULL, 11, 0, 1, 0, NULL, 201),
  (1122, 1002, '撤回流程',     'F', NULL, NULL, NULL, 'workflow:instance:withdraw', NULL, 12, 0, 1, 0, NULL, 201),
  (1123, 1002, '抄送流程',     'F', NULL, NULL, NULL, 'workflow:instance:cc',       NULL, 13, 0, 1, 0, NULL, 201),
  (1124, 1002, '查看流程轨迹', 'F', NULL, NULL, NULL, 'workflow:instance:diagram',  NULL, 14, 0, 1, 0, NULL, 201),
  (1125, 1002, '查询业务绑定', 'F', NULL, NULL, NULL, 'workflow:binding:query',     NULL, 15, 0, 1, 0, NULL, 201),

  -- 发起申请按钮
  (1131, 1003, '查询请假申请', 'F', NULL, NULL, NULL, 'business:leave:list',    NULL, 1, 0, 1, 0, NULL, 201),
  (1132, 1003, '发起请假申请', 'F', NULL, NULL, NULL, 'business:leave:create',  NULL, 2, 0, 1, 0, NULL, 201),
  (1133, 1003, '办理销假',     'F', NULL, NULL, NULL, 'business:leave:cancel',  NULL, 3, 0, 1, 0, NULL, 201),
  (1134, 1003, '查询报销申请', 'F', NULL, NULL, NULL, 'business:expense:list',  NULL, 4, 0, 1, 0, NULL, 201),
  (1135, 1003, '发起报销申请', 'F', NULL, NULL, NULL, 'business:expense:create', NULL, 5, 0, 1, 0, NULL, 201),
  (1136, 1003, '查询采购申请', 'F', NULL, NULL, NULL, 'business:purchase:list', NULL, 6, 0, 1, 0, NULL, 201),
  (1137, 1003, '发起采购申请', 'F', NULL, NULL, NULL, 'business:purchase:create', NULL, 7, 0, 1, 0, NULL, 201),
  (1138, 1003, '查询用印申请', 'F', NULL, NULL, NULL, 'business:seal:list',     NULL, 8, 0, 1, 0, NULL, 201),
  (1139, 1003, '发起用印申请', 'F', NULL, NULL, NULL, 'business:seal:create',   NULL, 9, 0, 1, 0, NULL, 201),

  -- 表单中心按钮
  (1141, 1004, '查询表单定义', 'F', NULL, NULL, NULL, 'business:form:list',    NULL, 1, 0, 1, 0, NULL, 201),
  (1142, 1004, '创建表单草稿', 'F', NULL, NULL, NULL, 'business:form:create',  NULL, 2, 0, 1, 0, NULL, 201),
  (1143, 1004, '发布表单定义', 'F', NULL, NULL, NULL, 'business:form:publish', NULL, 3, 0, 1, 0, NULL, 201),

  -- 公告中心按钮
  (1151, 1006, '阅读公告',     'F', NULL, NULL, NULL, 'collaboration:announcement:list',    NULL, 1, 0, 1, 0, NULL, 201),
  (1152, 1006, '管理公告',     'F', NULL, NULL, NULL, 'collaboration:announcement:manage',  NULL, 2, 0, 1, 0, NULL, 201),
  (1153, 1006, '新建公告',     'F', NULL, NULL, NULL, 'collaboration:announcement:create',  NULL, 3, 0, 1, 0, NULL, 201),
  (1154, 1006, '编辑公告',     'F', NULL, NULL, NULL, 'collaboration:announcement:update',  NULL, 4, 0, 1, 0, NULL, 201),
  (1155, 1006, '发布/下架公告', 'F', NULL, NULL, NULL, 'collaboration:announcement:publish', NULL, 5, 0, 1, 0, NULL, 201),
  (1156, 1006, '删除公告草稿', 'F', NULL, NULL, NULL, 'collaboration:announcement:delete',  NULL, 6, 0, 1, 0, NULL, 201),
  (1157, 1006, '公告已读统计', 'F', NULL, NULL, NULL, 'collaboration:announcement:stats',   NULL, 7, 0, 1, 0, NULL, 201),

  -- 会议室预约按钮
  (1161, 1007, '查看会议室',     'F', NULL, NULL, NULL, 'collaboration:meeting:room:list',    NULL, 1, 0, 1, 0, NULL, 201),
  (1162, 1007, '管理会议室',     'F', NULL, NULL, NULL, 'collaboration:meeting:room:manage',  NULL, 2, 0, 1, 0, NULL, 201),
  (1163, 1007, '查询会议预约',   'F', NULL, NULL, NULL, 'collaboration:meeting:booking:list', NULL, 3, 0, 1, 0, NULL, 201),
  (1164, 1007, '管理全部预约',   'F', NULL, NULL, NULL, 'collaboration:meeting:booking:manage', NULL, 4, 0, 1, 0, NULL, 201),
  (1165, 1007, '创建会议预约',   'F', NULL, NULL, NULL, 'collaboration:meeting:booking:create', NULL, 5, 0, 1, 0, NULL, 201),
  (1166, 1007, '取消会议预约',   'F', NULL, NULL, NULL, 'collaboration:meeting:booking:cancel', NULL, 6, 0, 1, 0, NULL, 201),

  -- 考勤与年假按钮
  (1171, 1008, '个人考勤',   'F', NULL, NULL, NULL, 'business:attendance:list',        NULL, 1, 0, 1, 0, NULL, 201),
  (1172, 1008, '考勤打卡',   'F', NULL, NULL, NULL, 'business:attendance:clock',       NULL, 2, 0, 1, 0, NULL, 201),
  (1173, 1008, '考勤管理',   'F', NULL, NULL, NULL, 'business:attendance:manage',      NULL, 3, 0, 1, 0, NULL, 201),
  (1174, 1008, '年假统计',   'F', NULL, NULL, NULL, 'business:attendance:annual:stats', NULL, 4, 0, 1, 0, NULL, 201),

  -- 文件中心按钮
  (1181, 1009, '查询文件',   'F', NULL, NULL, NULL, 'collaboration:file:list',     NULL, 1, 0, 1, 0, NULL, 201),
  (1182, 1009, '上传文件',   'F', NULL, NULL, NULL, 'collaboration:file:upload',   NULL, 2, 0, 1, 0, NULL, 201),
  (1183, 1009, '下载文件',   'F', NULL, NULL, NULL, 'collaboration:file:download', NULL, 3, 0, 1, 0, NULL, 201),
  (1184, 1009, '删除文件',   'F', NULL, NULL, NULL, 'collaboration:file:delete',   NULL, 4, 0, 1, 0, NULL, 201),
  (1185, 1009, '管理全部文件', 'F', NULL, NULL, NULL, 'collaboration:file:manage', NULL, 5, 0, 1, 0, NULL, 201),

  -- 系统管理与流程运维按钮（仅管理员）
  (1191, 1011, '查询系统菜单', 'F', NULL, NULL, NULL, 'system:menu:list',          NULL, 1, 0, 1, 0, NULL, 201),
  (1192, 1011, '查询操作日志', 'F', NULL, NULL, NULL, 'system:log:list',           NULL, 2, 0, 1, 0, NULL, 201),
  (1193, 1011, '查询用户（演示）', 'F', NULL, NULL, NULL, 'system:user:list',      NULL, 3, 0, 1, 0, NULL, 201),
  (1194, 1011, '新增用户（演示）', 'F', NULL, NULL, NULL, 'system:user:create',    NULL, 4, 0, 1, 0, NULL, 201),
  (1195, 1011, '删除用户（演示）', 'F', NULL, NULL, NULL, 'system:user:delete',    NULL, 5, 0, 1, 0, NULL, 201),
  (1196, 1011, '修改角色（演示）', 'F', NULL, NULL, NULL, 'system:role:update',    NULL, 6, 0, 1, 0, NULL, 201),
  (1197, 1011, '查询流程定义', 'F', NULL, NULL, NULL, 'workflow:definition:list',  NULL, 7, 0, 1, 0, NULL, 201),
  (1198, 1011, '部署流程定义', 'F', NULL, NULL, NULL, 'workflow:definition:deploy', NULL, 8, 0, 1, 0, NULL, 201),
  (1199, 1011, '启停流程定义', 'F', NULL, NULL, NULL, 'workflow:definition:update', NULL, 9, 0, 1, 0, NULL, 201);

-- 5) 角色授权
-- 5.1 系统管理员：全部菜单与按钮
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 301, id FROM sys_menu;

-- 5.2 普通员工 / 部门主管 / 财务人员 / 总经理：导航菜单（不含系统管理）
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.id
FROM (
  SELECT 302 AS role_id
  UNION ALL SELECT 303
  UNION ALL SELECT 304
  UNION ALL SELECT 305
) r
CROSS JOIN sys_menu m
WHERE m.id IN (1001, 1002, 1003, 1004, 1005, 1006, 1007, 1008, 1009);

-- 5.3 四个业务角色的公共按钮权限（看板、查询、自助发起、协同基础操作）
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.id
FROM (
  SELECT 302 AS role_id
  UNION ALL SELECT 303
  UNION ALL SELECT 304
  UNION ALL SELECT 305
) r
CROSS JOIN sys_menu m
WHERE m.permission IN (
  'dashboard:metrics:view',
  'workflow:task:todo',
  'workflow:task:done',
  'workflow:instance:started',
  'workflow:instance:cc-list',
  'workflow:task:urge',
  'workflow:instance:start',
  'workflow:instance:withdraw',
  'workflow:instance:cc',
  'workflow:instance:diagram',
  'workflow:binding:query',
  'business:leave:list',
  'business:leave:create',
  'business:leave:cancel',
  'business:expense:list',
  'business:expense:create',
  'business:purchase:list',
  'business:purchase:create',
  'business:seal:list',
  'business:seal:create',
  'business:form:list',
  'collaboration:announcement:list',
  'collaboration:meeting:room:list',
  'collaboration:meeting:booking:list',
  'collaboration:meeting:booking:create',
  'collaboration:meeting:booking:cancel',
  'business:attendance:list',
  'business:attendance:clock',
  'collaboration:file:list',
  'collaboration:file:upload',
  'collaboration:file:download',
  'collaboration:file:delete'
);

-- 5.4 审批角色（部门主管 / 财务人员 / 总经理）：审批动作权限
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.id
FROM (
  SELECT 303 AS role_id
  UNION ALL SELECT 304
  UNION ALL SELECT 305
) r
CROSS JOIN sys_menu m
WHERE m.permission IN (
  'workflow:task:approve',
  'workflow:task:reject',
  'workflow:task:transfer',
  'workflow:task:add-sign',
  'workflow:task:delegate'
);

-- 5.5 部门主管（含人事行政主管）：协同管理能力与考勤/文件管理
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 303, m.id
FROM sys_menu m
WHERE m.permission IN (
  'collaboration:announcement:manage',
  'collaboration:announcement:create',
  'collaboration:announcement:update',
  'collaboration:announcement:publish',
  'collaboration:announcement:delete',
  'collaboration:announcement:stats',
  'collaboration:meeting:room:manage',
  'collaboration:meeting:booking:manage',
  'business:attendance:manage',
  'business:attendance:annual:stats',
  'collaboration:file:manage'
);

-- 5.6 总经理：考勤管理/年假统计与文件管理
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 305, m.id
FROM sys_menu m
WHERE m.permission IN (
  'business:attendance:manage',
  'business:attendance:annual:stats',
  'collaboration:file:manage'
);