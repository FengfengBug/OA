package com.oa.collaboration.notice.service;

import java.util.Set;

/**
 * 公告通知领域常量（Task7.1）。
 */
public final class AnnouncementConstants {

    public static final String CATEGORY_NOTICE = "NOTICE";
    public static final String CATEGORY_POLICY = "POLICY";
    public static final String CATEGORY_ACTIVITY = "ACTIVITY";
    public static final String CATEGORY_SYSTEM = "SYSTEM";
    public static final Set<String> CATEGORIES = Set.of(
            CATEGORY_NOTICE, CATEGORY_POLICY, CATEGORY_ACTIVITY, CATEGORY_SYSTEM);

    public static final String PRIORITY_NORMAL = "NORMAL";
    public static final String PRIORITY_IMPORTANT = "IMPORTANT";
    public static final String PRIORITY_URGENT = "URGENT";
    public static final Set<String> PRIORITIES = Set.of(
            PRIORITY_NORMAL, PRIORITY_IMPORTANT, PRIORITY_URGENT);

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    public static final String STATUS_WITHDRAWN = "WITHDRAWN";
    public static final Set<String> STATUSES = Set.of(
            STATUS_DRAFT, STATUS_PUBLISHED, STATUS_WITHDRAWN);

    public static final String READ_ALL = "ALL";
    public static final String READ_READ = "READ";
    public static final String READ_UNREAD = "UNREAD";
    public static final Set<String> READ_STATUSES = Set.of(READ_ALL, READ_READ, READ_UNREAD);

    public static final int MAX_TITLE_LENGTH = 150;
    public static final int MAX_SUMMARY_LENGTH = 255;
    public static final int MAX_CONTENT_LENGTH = 20000;
    public static final int MAX_WITHDRAW_REASON_LENGTH = 200;
    public static final int MAX_KEYWORD_LENGTH = 64;
    public static final int LIST_SUMMARY_PREVIEW_LENGTH = 120;
    public static final int EVENT_CONTENT_PREVIEW_LENGTH = 160;

    private AnnouncementConstants() {
    }
}