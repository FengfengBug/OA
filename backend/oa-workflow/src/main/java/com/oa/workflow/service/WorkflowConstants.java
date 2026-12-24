package com.oa.workflow.service;

/**
 * 工作流运行期常量：Flowable 评论类型、标准流程变量名、自定义身份链接类型。
 */
public final class WorkflowConstants {

    public static final String COMMENT_APPROVE = "approve";
    public static final String COMMENT_REJECT = "reject";
    public static final String COMMENT_WITHDRAW = "withdraw";
    public static final String COMMENT_TRANSFER = "transfer";
    public static final String COMMENT_ADD_SIGN = "add_sign";
    public static final String COMMENT_DELEGATE = "delegate";
    public static final String COMMENT_URGE = "urge";
    /**
     * 抄送评论类型前缀：实际写入类型为 {@code cc:<接收人用户ID>}，用于按接收人检索且随流程历史永久保留。
     */
    public static final String COMMENT_CC_PREFIX = "cc:";

    public static final String VAR_INITIATOR_USER_ID = "initiatorUserId";
    public static final String VAR_INITIATOR_NAME = "initiatorName";
    public static final String VAR_INITIATOR_DEPT_ID = "initiatorDeptId";
    public static final String VAR_INITIATOR_ROLES = "initiatorRoles";
    public static final String VAR_FORM_KEY = "formKey";
    public static final String VAR_BUSINESS_KEY = "businessKey";
    public static final String VAR_ADD_SIGN_PARTICIPANTS = "wfAddSignParticipants";
    public static final String VAR_ADD_SIGN_APPROVED = "wfAddSignApproved";
    public static final String VAR_URGE_COUNT = "wfUrgeCount";

    public static final String IDENTITY_LINK_ADD_SIGN = "addSign";

    private WorkflowConstants() {
    }
}