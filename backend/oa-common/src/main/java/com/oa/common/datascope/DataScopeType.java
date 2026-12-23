package com.oa.common.datascope;

/**
 * 角色数据权限范围，取值与 {@code sys_role.data_scope} 一致。
 *
 * <p>{@link #NONE} 不是数据库可配置值，仅表示“无可见数据”的安全兜底：
 * 未认证、用户停用/删除、或本部门不可用时使用。</p>
 */
public enum DataScopeType {

    /** 本人（仅本人创建的数据）。 */
    SELF(1),
    /** 本部门。 */
    DEPT(2),
    /** 本部门及下级部门。 */
    DEPT_AND_CHILD(3),
    /** 全公司，不追加数据过滤条件。 */
    ALL(4),
    /** 内部兜底：无可见数据。 */
    NONE(0);

    private final int code;

    DataScopeType(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    /**
     * 按数据库编码解析数据权限范围。
     *
     * @param code 数据库 {@code sys_role.data_scope} 值
     * @return 对应枚举；未知或 {@code null} 返回 {@code null}
     */
    public static DataScopeType fromCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (DataScopeType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        return null;
    }
}