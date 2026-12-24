package com.oa.business.form.service;

/**
 * 动态表单定义常量：版本状态、字段类型、条件操作符与 JSON 结构限制。
 */
public final class FormConstants {

    public static final int SCHEMA_VERSION = 1;

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    public static final String STATUS_ARCHIVED = "ARCHIVED";

    public static final String TYPE_TEXT = "text";
    public static final String TYPE_TEXTAREA = "textarea";
    public static final String TYPE_NUMBER = "number";
    public static final String TYPE_SELECT = "select";
    public static final String TYPE_RADIO = "radio";
    public static final String TYPE_CHECKBOX = "checkbox";
    public static final String TYPE_SWITCH = "switch";
    public static final String TYPE_DATE = "date";
    public static final String TYPE_DATETIME = "datetime";

    public static final String OP_EQ = "eq";
    public static final String OP_NE = "ne";
    public static final String OP_GT = "gt";
    public static final String OP_GTE = "gte";
    public static final String OP_LT = "lt";
    public static final String OP_LTE = "lte";
    public static final String OP_IN = "in";
    public static final String OP_NOT_IN = "notIn";
    public static final String OP_CONTAINS = "contains";
    public static final String OP_NOT_EMPTY = "notEmpty";
    public static final String OP_EMPTY = "empty";

    public static final String LOGIC_ALL = "all";
    public static final String LOGIC_ANY = "any";

    public static final int MAX_FORM_KEY_LENGTH = 64;
    public static final int MAX_FORM_NAME_LENGTH = 128;
    public static final int MAX_DESCRIPTION_LENGTH = 500;
    public static final int MAX_SCHEMA_BYTES = 64 * 1024;
    public static final int MAX_FIELDS = 60;
    public static final int MAX_OPTIONS = 50;
    public static final int MAX_CONDITION_RULES = 8;
    public static final int MAX_VERSION = 9999;

    private FormConstants() {
    }
}