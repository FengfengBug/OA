package com.oa.common.log;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作日志注解：标注在控制器方法（或类）上，由 AOP 切面记录操作审计日志。
 *
 * <p>请求参数在落库前会递归脱敏（密码、令牌、密钥等字段替换为 {@code ***}）并截断，
 * 不会记录原始密码或令牌；日志写入失败不会影响业务请求结果。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OperationLog {

    /**
     * 业务模块名称，如“认证管理”“系统菜单”。
     */
    String module();

    /**
     * 操作名称，如“退出登录”“查询全部启用菜单树”。
     */
    String operation();

    /**
     * 操作类型，默认 {@link OperationType#OTHER}。
     */
    OperationType type() default OperationType.OTHER;

    /**
     * 是否记录脱敏后的请求参数，默认记录。
     */
    boolean saveParams() default true;
}