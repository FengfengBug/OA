package com.oa.common.datascope;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 数据权限注解：标记需要按当前登录用户的数据范围自动追加过滤条件的 Mapper 方法或接口。
 *
 * <p>数据权限默认不生效，只有标注了本注解的 Mapper 语句才会由 {@code DataPermissionInterceptor}
 * 注入条件，避免登录、权限加载等系统查询被误过滤。注解可以放在 Mapper 接口上（类级别默认），
 * 也可以放在具体方法上（方法级别优先）。</p>
 *
 * <p>使用约定：</p>
 * <ul>
 *   <li>{@link #table()} 必须填写语句中需要过滤的物理表名（如 {@code biz_leave_apply}）；
 *       多表关联时只过滤该表，并通过该表的别名限定列。</li>
 *   <li>业务表需要提供归属人列（默认 {@code created_by}）与归属部门列（默认 {@code dept_id}）。</li>
 *   <li>如某个方法确需跳过数据权限（例如后台定时任务全量扫描），可额外标注 MyBatis-Plus 的
 *       {@code @InterceptorIgnore(dataPermission = "true")}。</li>
 * </ul>
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DataPermission {

    /**
     * 需要应用数据权限过滤的物理表名。
     */
    String table();

    /**
     * 部门归属列名，默认 {@code dept_id}。
     */
    String deptColumn() default "dept_id";

    /**
     * 数据归属人列名，默认 {@code created_by}。
     */
    String ownerColumn() default "created_by";
}