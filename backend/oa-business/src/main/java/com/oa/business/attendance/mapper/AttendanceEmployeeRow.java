package com.oa.business.attendance.mapper;

/**
 * 考勤员工查询行（sys_user 与 sys_dept 快照）。
 */
public class AttendanceEmployeeRow {

    private Long userId;
    private String username;
    private String realName;
    private Long deptId;
    private String deptName;

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public Long getDeptId() {
        return deptId;
    }

    public void setDeptId(Long deptId) {
        this.deptId = deptId;
    }

    public String getDeptName() {
        return deptName;
    }

    public void setDeptName(String deptName) {
        this.deptName = deptName;
    }

    public String displayName() {
        return realName == null || realName.isBlank() ? username : realName;
    }
}