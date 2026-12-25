package com.oa.collaboration.notice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.collaboration.notice.dto.AnnouncementCommand;
import com.oa.collaboration.notice.dto.AnnouncementDetail;
import com.oa.collaboration.notice.dto.AnnouncementManageSummary;
import com.oa.collaboration.notice.dto.AnnouncementOverview;
import com.oa.collaboration.notice.dto.AnnouncementReadAllResult;
import com.oa.collaboration.notice.dto.AnnouncementReadResult;
import com.oa.collaboration.notice.dto.AnnouncementRecipient;
import com.oa.collaboration.notice.dto.AnnouncementStats;
import com.oa.collaboration.notice.dto.AnnouncementSummary;
import com.oa.collaboration.notice.entity.Announcement;
import com.oa.collaboration.notice.entity.AnnouncementRead;
import com.oa.collaboration.notice.event.AnnouncementPublishedEvent;
import com.oa.collaboration.notice.mapper.AnnouncementMapper;
import com.oa.collaboration.notice.mapper.AnnouncementOverviewRow;
import com.oa.collaboration.notice.mapper.AnnouncementReadCount;
import com.oa.collaboration.notice.mapper.AnnouncementReadMapper;
import com.oa.collaboration.notice.mapper.AnnouncementRecipientMapper;
import com.oa.collaboration.notice.mapper.AnnouncementRecipientRow;
import com.oa.collaboration.notice.mapper.AnnouncementUserRow;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 公告通知领域服务（Task7.1）。
 *
 * <p>生命周期：草稿（DRAFT）→ 发布（PUBLISHED）→ 下架（WITHDRAWN）；仅草稿可编辑/删除，仅已发布可下架。
 * 发布时在事务提交后发布 {@link AnnouncementPublishedEvent} 供 SSE 实时通知，并自动写入发布操作人的已读回执。
 * 统计口径为当前启用且未删除的系统用户；列表曝光与已读回执均按当前用户隔离。</p>
 */
@Service
public class AnnouncementService {

    private static final Logger log = LoggerFactory.getLogger(AnnouncementService.class);
    private static final DateTimeFormatter NOTICE_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final int MAX_PAGE_SIZE = 100;

    private final AnnouncementMapper announcementMapper;
    private final AnnouncementReadMapper readMapper;
    private final AnnouncementRecipientMapper recipientMapper;
    private final ApplicationEventPublisher eventPublisher;

    public AnnouncementService(AnnouncementMapper announcementMapper,
            AnnouncementReadMapper readMapper,
            AnnouncementRecipientMapper recipientMapper,
            ApplicationEventPublisher eventPublisher) {
        this.announcementMapper = announcementMapper;
        this.readMapper = readMapper;
        this.recipientMapper = recipientMapper;
        this.eventPublisher = eventPublisher;
    }

    // ---------------------------------------------------------------------
    // 管理端：草稿、编辑、发布、下架、删除
    // ---------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementDetail create(AnnouncementCommand command, Long operatorId) {
        AnnouncementUserRow operator = requireOperator(operatorId);
        ValidatedDraft draft = validateDraft(command);
        LocalDateTime now = now();
        Announcement announcement = new Announcement();
        announcement.setNoticeNo(generateNoticeNo(now));
        announcement.setTitle(draft.title());
        announcement.setCategory(draft.category());
        announcement.setPriority(draft.priority());
        announcement.setPinned(draft.pinned());
        announcement.setSummary(draft.summary());
        announcement.setContent(draft.content());
        announcement.setStatus(AnnouncementConstants.STATUS_DRAFT);
        announcement.setPublisherId(operator.getUserId());
        announcement.setPublisherName(operator.getRealName());
        announcement.setDeleted(0);
        announcement.setCreatedBy(operatorId);
        announcement.setUpdatedBy(operatorId);
        announcement.setCreatedAt(now);
        announcement.setUpdatedAt(now);
        announcementMapper.insert(announcement);
        return mapDetail(announcement, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementDetail update(Long id, AnnouncementCommand command, Long operatorId) {
        requireOperatorId(operatorId);
        ValidatedDraft draft = validateDraft(command);
        Announcement existing = requireActive(id);
        if (!AnnouncementConstants.STATUS_DRAFT.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "仅草稿状态的公告可编辑");
        }
        LocalDateTime now = now();
        existing.setTitle(draft.title());
        existing.setCategory(draft.category());
        existing.setPriority(draft.priority());
        existing.setPinned(draft.pinned());
        existing.setSummary(draft.summary());
        existing.setContent(draft.content());
        existing.setUpdatedBy(operatorId);
        existing.setUpdatedAt(now);
        int updated = announcementMapper.updateDraft(existing);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "公告状态已变更，无法编辑");
        }
        return mapDetail(existing, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementDetail publish(Long id, Long operatorId) {
        AnnouncementUserRow operator = requireOperator(operatorId);
        Announcement existing = requireActive(id);
        if (!AnnouncementConstants.STATUS_DRAFT.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "仅草稿状态的公告可发布");
        }
        LocalDateTime now = now();
        if (announcementMapper.publishDraft(id, operatorId, now) == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "公告状态已变更，无法发布");
        }
        readMapper.insertIgnore(id, operatorId, now);
        existing.setStatus(AnnouncementConstants.STATUS_PUBLISHED);
        existing.setPublishedAt(now);
        existing.setUpdatedBy(operatorId);
        existing.setUpdatedAt(now);

        List<Long> recipientIds = recipientMapper.selectActiveUserIds();
        AnnouncementPublishedEvent event = new AnnouncementPublishedEvent(
                existing.getId(), existing.getNoticeNo(), existing.getTitle(), existing.getSummary(),
                preview(existing.getContent(), AnnouncementConstants.EVENT_CONTENT_PREVIEW_LENGTH),
                existing.getCategory(), existing.getPriority(), operator.getUserId(), operator.getRealName(),
                recipientIds, now);
        publishAfterCommit(event);
        return mapDetail(existing, now);
    }

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementDetail withdraw(Long id, String reason, Long operatorId) {
        requireOperatorId(operatorId);
        String normalizedReason = normalizeWithdrawReason(reason);
        Announcement existing = requireActive(id);
        if (!AnnouncementConstants.STATUS_PUBLISHED.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "仅已发布状态的公告可下架");
        }
        LocalDateTime now = now();
        if (announcementMapper.withdrawPublished(id, operatorId, normalizedReason, now) == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "公告状态已变更，无法下架");
        }
        existing.setStatus(AnnouncementConstants.STATUS_WITHDRAWN);
        existing.setWithdrawnAt(now);
        existing.setWithdrawnBy(operatorId);
        existing.setWithdrawReason(normalizedReason);
        existing.setUpdatedBy(operatorId);
        existing.setUpdatedAt(now);
        AnnouncementRead read = readMapper.selectByNoticeAndUser(id, operatorId);
        return mapDetail(existing, read == null ? null : read.getReadAt());
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, Long operatorId) {
        requireOperatorId(operatorId);
        Announcement existing = requireActive(id);
        if (!AnnouncementConstants.STATUS_DRAFT.equals(existing.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "仅草稿状态的公告可删除");
        }
        LocalDateTime now = now();
        if (announcementMapper.softDeleteDraft(id, operatorId, now) == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "公告状态已变更，无法删除");
        }
    }

    // ---------------------------------------------------------------------
    // 阅读端：列表、详情、已读标记、概览
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResult<AnnouncementSummary> pagePublished(int page, int size, String category,
            String priority, String readStatus, String keyword, Long userId) {
        int safePage = validatePage(page);
        int safeSize = validateSize(size);
        String categoryFilter = normalizeOptionalCategory(category);
        String priorityFilter = normalizeOptionalPriority(priority);
        String readFilter = normalizeReadStatus(readStatus);
        String keywordFilter = normalizeKeyword(keyword);
        IPage<Announcement> result = announcementMapper.selectPublishedPage(
                new Page<>(safePage, safeSize), userId, categoryFilter, priorityFilter, readFilter, keywordFilter);
        List<Announcement> rows = result.getRecords() == null ? List.of() : result.getRecords();
        Map<Long, LocalDateTime> readAtByNotice = readAtMap(userId, rows);
        List<AnnouncementSummary> records = rows.stream()
                .map(row -> mapSummary(row, readAtByNotice.get(row.getId())))
                .toList();
        return PageResult.of(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    @Transactional(readOnly = true)
    public AnnouncementDetail detail(Long id, Long userId, boolean canManage) {
        Announcement announcement = requireActive(id);
        if (!AnnouncementConstants.STATUS_PUBLISHED.equals(announcement.getStatus()) && !canManage) {
            throw new BusinessException(ResultCode.NOT_FOUND, "公告不存在");
        }
        AnnouncementRead read = userId == null ? null : readMapper.selectByNoticeAndUser(id, userId);
        return mapDetail(announcement, read == null ? null : read.getReadAt());
    }

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementReadResult markRead(Long id, Long userId) {
        requireOperatorId(userId);
        Announcement announcement = requireActive(id);
        if (!AnnouncementConstants.STATUS_PUBLISHED.equals(announcement.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "仅已发布公告可标记已读");
        }
        AnnouncementRead existing = readMapper.selectByNoticeAndUser(id, userId);
        if (existing != null) {
            return new AnnouncementReadResult(id, toInstant(existing.getReadAt()), true);
        }
        LocalDateTime now = now();
        int inserted = readMapper.insertIgnore(id, userId, now);
        if (inserted == 0) {
            AnnouncementRead raced = readMapper.selectByNoticeAndUser(id, userId);
            LocalDateTime readAt = raced == null ? now : raced.getReadAt();
            return new AnnouncementReadResult(id, toInstant(readAt), true);
        }
        return new AnnouncementReadResult(id, toInstant(now), false);
    }

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementReadAllResult markAllRead(Long userId) {
        requireOperatorId(userId);
        int marked = readMapper.insertMissingForPublished(userId, now());
        return new AnnouncementReadAllResult(Math.max(0, marked), 0);
    }

    @Transactional(readOnly = true)
    public AnnouncementOverview overview(Long userId) {
        AnnouncementOverviewRow row = recipientMapper.selectUserOverview(userId);
        if (row == null) {
            return new AnnouncementOverview(0, 0, 0, 0);
        }
        long published = nonNegative(row.getPublishedCount());
        long read = Math.min(nonNegative(row.getReadCount()), published);
        long urgentUnread = nonNegative(row.getUrgentUnreadCount());
        return new AnnouncementOverview(published, read, published - read, urgentUnread);
    }

    // ---------------------------------------------------------------------
    // 管理端查询与已读/未读统计
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResult<AnnouncementManageSummary> managePage(int page, int size, String status,
            String category, String priority, String keyword) {
        int safePage = validatePage(page);
        int safeSize = validateSize(size);
        String statusFilter = normalizeOptionalStatus(status);
        String categoryFilter = normalizeOptionalCategory(category);
        String priorityFilter = normalizeOptionalPriority(priority);
        String keywordFilter = normalizeKeyword(keyword);
        IPage<Announcement> result = announcementMapper.selectManagePage(
                new Page<>(safePage, safeSize), statusFilter, categoryFilter, priorityFilter, keywordFilter);
        List<Announcement> rows = result.getRecords() == null ? List.of() : result.getRecords();
        long totalRecipients = Math.max(0, recipientMapper.countActiveUsers());
        Map<Long, Long> readCounts = readCountMap(rows);
        List<AnnouncementManageSummary> records = rows.stream().map(row -> {
            long readCount = Math.min(totalRecipients, readCounts.getOrDefault(row.getId(), 0L));
            long unreadCount = Math.max(0, totalRecipients - readCount);
            return new AnnouncementManageSummary(
                    row.getId(), row.getNoticeNo(), row.getTitle(), displaySummary(row),
                    row.getCategory(), row.getPriority(), isPinned(row), row.getStatus(),
                    row.getPublisherId(), row.getPublisherName(), toInstant(row.getPublishedAt()),
                    toInstant(row.getWithdrawnAt()), toInstant(row.getCreatedAt()),
                    toInstant(row.getUpdatedAt()), totalRecipients, readCount, unreadCount,
                    readRate(readCount, totalRecipients));
        }).toList();
        return PageResult.of(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    @Transactional(readOnly = true)
    public AnnouncementStats stats(Long id) {
        Announcement announcement = requireActive(id);
        if (AnnouncementConstants.STATUS_DRAFT.equals(announcement.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "草稿公告尚未发布，暂无已读统计");
        }
        long totalRecipients = Math.max(0, recipientMapper.countActiveUsers());
        long readCount = readCountFor(id, totalRecipients);
        long unreadCount = Math.max(0, totalRecipients - readCount);
        return new AnnouncementStats(
                announcement.getId(), announcement.getNoticeNo(), announcement.getTitle(),
                announcement.getStatus(), announcement.getPublisherName(),
                toInstant(announcement.getPublishedAt()), toInstant(announcement.getWithdrawnAt()),
                totalRecipients, readCount, unreadCount, readRate(readCount, totalRecipients));
    }

    @Transactional(readOnly = true)
    public PageResult<AnnouncementRecipient> recipients(Long id, int page, int size,
            String readStatus, String keyword) {
        int safePage = validatePage(page);
        int safeSize = validateSize(size);
        Announcement announcement = requireActive(id);
        if (AnnouncementConstants.STATUS_DRAFT.equals(announcement.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "草稿公告尚未发布，暂无已读统计");
        }
        String readFilter = normalizeReadStatus(readStatus);
        String keywordFilter = normalizeKeyword(keyword);
        IPage<AnnouncementRecipientRow> result = recipientMapper.selectRecipientPage(
                new Page<>(safePage, safeSize), id, readFilter, keywordFilter);
        List<AnnouncementRecipientRow> rows = result.getRecords() == null ? List.of() : result.getRecords();
        List<AnnouncementRecipient> records = rows.stream()
                .map(row -> new AnnouncementRecipient(
                        row.getUserId(), row.getUsername(), row.getRealName(), row.getDeptName(),
                        Integer.valueOf(1).equals(row.getReadFlag()), toInstant(row.getReadAt())))
                .toList();
        return PageResult.of(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    // ---------------------------------------------------------------------
    // 内部辅助
    // ---------------------------------------------------------------------

    private AnnouncementUserRow requireOperator(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        AnnouncementUserRow operator = recipientMapper.selectActiveUserById(operatorId);
        if (operator == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "当前用户不存在或已停用");
        }
        return operator;
    }

    private void requireOperatorId(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
    }

    private Announcement requireActive(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(ResultCode.NOT_FOUND, "公告不存在");
        }
        Announcement announcement = announcementMapper.selectActiveById(id);
        if (announcement == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "公告不存在");
        }
        return announcement;
    }

    private ValidatedDraft validateDraft(AnnouncementCommand command) {
        if (command == null) {
            throw validation("公告内容不能为空");
        }
        String title = trimToNull(command.title());
        if (title == null) {
            throw validation("公告标题不能为空");
        }
        if (codePointLength(title) > AnnouncementConstants.MAX_TITLE_LENGTH) {
            throw validation("公告标题长度不能超过 " + AnnouncementConstants.MAX_TITLE_LENGTH);
        }
        String category = normalizeOptionalCategory(command.category());
        if (category == null) {
            throw validation("公告分类不能为空");
        }
        String priority = normalizeOptionalPriority(command.priority());
        if (priority == null) {
            priority = AnnouncementConstants.PRIORITY_NORMAL;
        }
        String summary = trimToNull(command.summary());
        if (summary != null && codePointLength(summary) > AnnouncementConstants.MAX_SUMMARY_LENGTH) {
            throw validation("公告摘要长度不能超过 " + AnnouncementConstants.MAX_SUMMARY_LENGTH);
        }
        String content = trimToNull(command.content());
        if (content == null) {
            throw validation("公告正文不能为空");
        }
        if (codePointLength(content) > AnnouncementConstants.MAX_CONTENT_LENGTH) {
            throw validation("公告正文长度不能超过 " + AnnouncementConstants.MAX_CONTENT_LENGTH);
        }
        int pinned = Boolean.TRUE.equals(command.pinned()) ? 1 : 0;
        return new ValidatedDraft(title, category, priority, pinned, summary, content);
    }

    private String normalizeOptionalCategory(String raw) {
        String value = raw == null ? null : raw.trim().toUpperCase(Locale.ROOT);
        if (value == null || value.isEmpty()) {
            return null;
        }
        if (!AnnouncementConstants.CATEGORIES.contains(value)) {
            throw validation("公告分类必须为 NOTICE/POLICY/ACTIVITY/SYSTEM 之一");
        }
        return value;
    }

    private String normalizeOptionalPriority(String raw) {
        String value = raw == null ? null : raw.trim().toUpperCase(Locale.ROOT);
        if (value == null || value.isEmpty()) {
            return null;
        }
        if (!AnnouncementConstants.PRIORITIES.contains(value)) {
            throw validation("公告优先级必须为 NORMAL/IMPORTANT/URGENT 之一");
        }
        return value;
    }

    private String normalizeOptionalStatus(String raw) {
        String value = raw == null ? null : raw.trim().toUpperCase(Locale.ROOT);
        if (value == null || value.isEmpty()) {
            return null;
        }
        if (!AnnouncementConstants.STATUSES.contains(value)) {
            throw validation("公告状态必须为 DRAFT/PUBLISHED/WITHDRAWN 之一");
        }
        return value;
    }

    private String normalizeReadStatus(String raw) {
        String value = raw == null ? AnnouncementConstants.READ_ALL : raw.trim().toUpperCase(Locale.ROOT);
        if (value.isEmpty()) {
            return AnnouncementConstants.READ_ALL;
        }
        if (!AnnouncementConstants.READ_STATUSES.contains(value)) {
            throw validation("已读筛选必须为 ALL/READ/UNREAD 之一");
        }
        return value;
    }

    private String normalizeKeyword(String raw) {
        String value = trimToNull(raw);
        if (value != null && codePointLength(value) > AnnouncementConstants.MAX_KEYWORD_LENGTH) {
            throw validation("查询关键字长度不能超过 " + AnnouncementConstants.MAX_KEYWORD_LENGTH);
        }
        return value;
    }

    private String normalizeWithdrawReason(String raw) {
        String value = trimToNull(raw);
        if (value != null && codePointLength(value) > AnnouncementConstants.MAX_WITHDRAW_REASON_LENGTH) {
            throw validation("下架原因长度不能超过 " + AnnouncementConstants.MAX_WITHDRAW_REASON_LENGTH);
        }
        return value;
    }

    private int validatePage(int page) {
        if (page < 1) {
            throw validation("页码必须大于等于 1");
        }
        return page;
    }

    private int validateSize(int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw validation("每页条数必须在 1–" + MAX_PAGE_SIZE + " 之间");
        }
        return size;
    }

    private Map<Long, LocalDateTime> readAtMap(Long userId, List<Announcement> rows) {
        if (userId == null || rows.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = rows.stream().map(Announcement::getId).filter(java.util.Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<AnnouncementRead> reads = readMapper.selectByUserAndNoticeIds(userId, ids);
        Map<Long, LocalDateTime> result = new HashMap<>();
        if (reads != null) {
            for (AnnouncementRead read : reads) {
                if (read != null && read.getNoticeId() != null) {
                    result.put(read.getNoticeId(), read.getReadAt());
                }
            }
        }
        return result;
    }

    private Map<Long, Long> readCountMap(List<Announcement> rows) {
        List<Long> ids = rows.stream().map(Announcement::getId).filter(java.util.Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<AnnouncementReadCount> counts = announcementMapper.selectReadCounts(ids);
        Map<Long, Long> result = new HashMap<>();
        if (counts != null) {
            for (AnnouncementReadCount count : counts) {
                if (count != null && count.getNoticeId() != null) {
                    result.put(count.getNoticeId(), nonNegative(count.getReadCount()));
                }
            }
        }
        return result;
    }

    private long readCountFor(Long noticeId, long totalRecipients) {
        if (totalRecipients <= 0) {
            return 0L;
        }
        List<AnnouncementReadCount> counts = announcementMapper.selectReadCounts(List.of(noticeId));
        long count = 0L;
        if (counts != null) {
            for (AnnouncementReadCount item : counts) {
                if (item != null && noticeId.equals(item.getNoticeId())) {
                    count = nonNegative(item.getReadCount());
                    break;
                }
            }
        }
        return Math.min(totalRecipients, count);
    }

    private AnnouncementSummary mapSummary(Announcement row, LocalDateTime readAt) {
        return new AnnouncementSummary(
                row.getId(), row.getNoticeNo(), row.getTitle(), displaySummary(row),
                row.getCategory(), row.getPriority(), isPinned(row), row.getStatus(),
                row.getPublisherName(), toInstant(row.getPublishedAt()), toInstant(row.getCreatedAt()),
                readAt != null, toInstant(readAt));
    }

    private AnnouncementDetail mapDetail(Announcement row, LocalDateTime readAt) {
        return new AnnouncementDetail(
                row.getId(), row.getNoticeNo(), row.getTitle(), row.getCategory(), row.getPriority(),
                isPinned(row), row.getSummary(), row.getContent(), row.getStatus(),
                row.getPublisherId(), row.getPublisherName(), toInstant(row.getPublishedAt()),
                toInstant(row.getWithdrawnAt()), row.getWithdrawnBy(), row.getWithdrawReason(),
                toInstant(row.getCreatedAt()), toInstant(row.getUpdatedAt()),
                readAt != null, toInstant(readAt));
    }

    private void publishAfterCommit(AnnouncementPublishedEvent event) {
        if (event == null || event.recipientUserIds().isEmpty()) {
            return;
        }
        Runnable dispatch = () -> {
            try {
                eventPublisher.publishEvent(event);
            } catch (RuntimeException ex) {
                log.warn("发布公告实时通知事件失败: noticeId={}, reason={}", event.noticeId(), ex.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch.run();
                }
            });
        } else {
            dispatch.run();
        }
    }

    private static String displaySummary(Announcement row) {
        if (row.getSummary() != null && !row.getSummary().isBlank()) {
            return row.getSummary();
        }
        return preview(row.getContent(), AnnouncementConstants.LIST_SUMMARY_PREVIEW_LENGTH);
    }

    private static String preview(String text, int maxCodePoints) {
        if (text == null) {
            return "";
        }
        String collapsed = text.replaceAll("\\s+", " ").trim();
        if (collapsed.isEmpty()) {
            return "";
        }
        if (codePointLength(collapsed) <= maxCodePoints) {
            return collapsed;
        }
        return truncate(collapsed, maxCodePoints) + "…";
    }

    private static String truncate(String text, int maxCodePoints) {
        if (text == null) {
            return "";
        }
        int codePoints = text.codePointCount(0, text.length());
        if (codePoints <= maxCodePoints) {
            return text;
        }
        int endIndex = text.offsetByCodePoints(0, maxCodePoints);
        return text.substring(0, endIndex);
    }

    private static int codePointLength(String text) {
        return text == null ? 0 : text.codePointCount(0, text.length());
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }

    private static String generateNoticeNo(LocalDateTime now) {
        String random = UUID.randomUUID().toString().replace("-", "")
                .substring(0, 8).toUpperCase(Locale.ROOT);
        return "AN-" + now.format(NOTICE_DATE) + "-" + random;
    }

    private static BigDecimal readRate(long readCount, long totalRecipients) {
        if (totalRecipients <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(Math.min(readCount, totalRecipients))
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(totalRecipients), 2, RoundingMode.HALF_UP);
    }

    private static boolean isPinned(Announcement row) {
        return Integer.valueOf(1).equals(row.getPinned());
    }

    private static Instant toInstant(LocalDateTime time) {
        return time == null ? null : time.atZone(ZONE).toInstant();
    }

    private static long nonNegative(Long value) {
        return value == null || value < 0 ? 0L : value;
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ResultCode.VALIDATION_ERROR, message);
    }

    private record ValidatedDraft(
            String title, String category, String priority, int pinned, String summary, String content) {
    }
}