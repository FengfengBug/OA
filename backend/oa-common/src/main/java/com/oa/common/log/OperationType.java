package com.oa.common.log;

/**
 * 操作日志类型。
 *
 * <p>与 {@code sys_oper_log.oper_type} 的取值保持一致。</p>
 */
public enum OperationType {

    /** 登录（由登录日志链路记录，供扩展使用） */
    LOGIN,
    /** 退出登录 */
    LOGOUT,
    /** 刷新访问令牌 */
    REFRESH,
    /** 新增 */
    CREATE,
    /** 修改 */
    UPDATE,
    /** 删除 */
    DELETE,
    /** 查询 */
    QUERY,
    /** 导出 */
    EXPORT,
    /** 导入 */
    IMPORT,
    /** 其他 */
    OTHER
}