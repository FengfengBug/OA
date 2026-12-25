package com.oa.collaboration.file.dto;

/**
 * 文件上传人档案（用于上传时写入显示名与部门快照）。
 */
public class FileUserProfile {

    private Long userId;
    private String realName;
    private String username;
    private Long deptId;
    private String deptName;

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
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
        if (realName != null && !realName.isBlank()) {
            return realName.trim();
        }
        return username == null ? "" : username.trim();
    }
}