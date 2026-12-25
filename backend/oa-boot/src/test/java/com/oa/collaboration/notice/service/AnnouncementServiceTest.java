package com.oa.collaboration.notice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 公告通知服务单元测试（Task7.1）：生命周期、权限外校验、已读幂等与统计口径。
 */
class AnnouncementServiceTest {

    private static final long OPERATOR_ID = 1L;
    private static final long READER_ID = 2L;
    private static final long NOTICE_ID = 101L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    private AnnouncementMapper announcementMapper;
    private AnnouncementReadMapper readMapper;
    private AnnouncementRecipientMapper recipientMapper;
    private ApplicationEventPublisher eventPublisher;
    private AnnouncementService service;

    @BeforeEach
    void setUp() {
        announcementMapper = mock(AnnouncementMapper.class);
        readMapper = mock(AnnouncementReadMapper.class);
        recipientMapper = mock(AnnouncementRecipientMapper.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        service = new AnnouncementService(announcementMapper, readMapper, recipientMapper, eventPublisher);
    }

    @Test
    void createsDraftWithNormalizedFieldsAndGeneratedNoticeNo() {
        when(recipientMapper.selectActiveUserById(OPERATOR_ID)).thenReturn(operator());
        when(announcementMapper.insert(any(Announcement.class))).thenAnswer(invocation -> {
            Announcement entity = invocation.getArgument(0);
            entity.setId(NOTICE_ID);
            return 1;
        });

        AnnouncementDetail detail = service.create(new AnnouncementCommand(
                "  关于元旦放假安排的通知  ", "policy", "", null, "  放假三天  ", "  请提前安排值班。  "), OPERATOR_ID);

        ArgumentCaptor<Announcement> captor = ArgumentCaptor.forClass(Announcement.class);
        verify(announcementMapper).insert(captor.capture());
        Announcement saved = captor.getValue();
        assertThat(saved.getNoticeNo()).matches("^AN-\\d{8}-[0-9A-F]{8}$");
        assertThat(saved.getTitle()).isEqualTo("关于元旦放假安排的通知");
        assertThat(saved.getCategory()).isEqualTo("POLICY");
        assertThat(saved.getPriority()).isEqualTo("NORMAL");
        assertThat(saved.getPinned()).isZero();
        assertThat(saved.getSummary()).isEqualTo("放假三天");
        assertThat(saved.getContent()).isEqualTo("请提前安排值班。");
        assertThat(saved.getStatus()).isEqualTo("DRAFT");
        assertThat(saved.getPublisherId()).isEqualTo(OPERATOR_ID);
        assertThat(saved.getPublisherName()).isEqualTo("发布人");
        assertThat(saved.getDeleted()).isZero();
        assertThat(saved.getCreatedBy()).isEqualTo(OPERATOR_ID);

        assertThat(detail.id()).isEqualTo(NOTICE_ID);
        assertThat(detail.status()).isEqualTo("DRAFT");
        assertThat(detail.pinned()).isFalse();
        assertThat(detail.read()).isFalse();
        assertThat(detail.readAt()).isNull();
        assertThat(detail.publishedAt()).isNull();
    }

    @Test
    void rejectsInvalidDraftFields() {
        when(recipientMapper.selectActiveUserById(OPERATOR_ID)).thenReturn(operator());

        assertValidation(() -> service.create(new AnnouncementCommand(" ", "NOTICE", null, false, null, "正文"), OPERATOR_ID));
        assertValidation(() -> service.create(new AnnouncementCommand("标题", "OTHER", null, false, null, "正文"), OPERATOR_ID));
        assertValidation(() -> service.create(new AnnouncementCommand("标题", "NOTICE", "LOW", false, null, "正文"), OPERATOR_ID));
        assertValidation(() -> service.create(new AnnouncementCommand("标题", "NOTICE", null, false, null, " "), OPERATOR_ID));
        assertValidation(() -> service.create(new AnnouncementCommand("题".repeat(151), "NOTICE", null, false, null, "正文"), OPERATOR_ID));
        assertValidation(() -> service.create(new AnnouncementCommand("标题", "NOTICE", null, false, "摘".repeat(256), "正文"), OPERATOR_ID));
        assertValidation(() -> service.create(new AnnouncementCommand("标题", "NOTICE", null, false, null, "文".repeat(20001)), OPERATOR_ID));
        verify(announcementMapper, never()).insert(any(Announcement.class));
    }

    @Test
    void rejectsCreateForInactiveOperator() {
        when(recipientMapper.selectActiveUserById(OPERATOR_ID)).thenReturn(null);

        assertThatThrownBy(() -> service.create(new AnnouncementCommand("标题", "NOTICE", null, false, null, "正文"), OPERATOR_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(ResultCode.UNAUTHORIZED);
        verify(announcementMapper, never()).insert(any(Announcement.class));
    }

    @Test
    void updatesOnlyDraftAndRejectsNonDraftOrMissing() {
        Announcement draft = announcement(NOTICE_ID, "DRAFT");
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(draft);
        when(announcementMapper.updateDraft(any(Announcement.class))).thenReturn(1);

        AnnouncementDetail detail = service.update(NOTICE_ID,
                new AnnouncementCommand(" 新标题 ", "activity", "urgent", true, " 新摘要 ", " 新正文 "), OPERATOR_ID);

        ArgumentCaptor<Announcement> captor = ArgumentCaptor.forClass(Announcement.class);
        verify(announcementMapper).updateDraft(captor.capture());
        assertThat(captor.getValue().getTitle()).isEqualTo("新标题");
        assertThat(captor.getValue().getCategory()).isEqualTo("ACTIVITY");
        assertThat(captor.getValue().getPriority()).isEqualTo("URGENT");
        assertThat(captor.getValue().getPinned()).isEqualTo(1);
        assertThat(captor.getValue().getSummary()).isEqualTo("新摘要");
        assertThat(captor.getValue().getContent()).isEqualTo("新正文");
        assertThat(detail.pinned()).isTrue();

        Announcement published = announcement(102L, "PUBLISHED");
        when(announcementMapper.selectActiveById(102L)).thenReturn(published);
        assertConflict(() -> service.update(102L,
                new AnnouncementCommand("标题", "NOTICE", null, false, null, "正文"), OPERATOR_ID));

        when(announcementMapper.selectActiveById(999L)).thenReturn(null);
        assertThatThrownBy(() -> service.update(999L,
                new AnnouncementCommand("标题", "NOTICE", null, false, null, "正文"), OPERATOR_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(ResultCode.NOT_FOUND);
    }

    @Test
    void updateRejectsConcurrentStatusChange() {
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(announcement(NOTICE_ID, "DRAFT"));
        when(announcementMapper.updateDraft(any(Announcement.class))).thenReturn(0);

        assertConflict(() -> service.update(NOTICE_ID,
                new AnnouncementCommand("标题", "NOTICE", null, false, null, "正文"), OPERATOR_ID));
    }

    @Test
    void publishMarksOperatorReadAndPublishesEventAfterCommit() {
        Announcement draft = announcement(NOTICE_ID, "DRAFT");
        draft.setSummary(null);
        draft.setContent("第一行内容\n" + "公告正文".repeat(60));
        draft.setPriority("URGENT");
        when(recipientMapper.selectActiveUserById(OPERATOR_ID)).thenReturn(operator());
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(draft);
        when(announcementMapper.publishDraft(eq(NOTICE_ID), eq(OPERATOR_ID), any(LocalDateTime.class))).thenReturn(1);
        when(recipientMapper.selectActiveUserIds()).thenReturn(List.of(1L, 2L, 3L));

        TransactionSynchronizationManager.initSynchronization();
        try {
            AnnouncementDetail detail = service.publish(NOTICE_ID, OPERATOR_ID);

            verify(readMapper).insertIgnore(eq(NOTICE_ID), eq(OPERATOR_ID), any(LocalDateTime.class));
            verify(eventPublisher, never()).publishEvent(any());
            assertThat(detail.status()).isEqualTo("PUBLISHED");
            assertThat(detail.read()).isTrue();
            assertThat(detail.readAt()).isNotNull();
            assertThat(detail.publishedAt()).isNotNull();

            List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
            assertThat(synchronizations).hasSize(1);
            synchronizations.forEach(TransactionSynchronization::afterCommit);

            ArgumentCaptor<AnnouncementPublishedEvent> captor = ArgumentCaptor.forClass(AnnouncementPublishedEvent.class);
            verify(eventPublisher).publishEvent(captor.capture());
            AnnouncementPublishedEvent event = captor.getValue();
            assertThat(event.noticeId()).isEqualTo(NOTICE_ID);
            assertThat(event.noticeNo()).isEqualTo(draft.getNoticeNo());
            assertThat(event.title()).isEqualTo(draft.getTitle());
            assertThat(event.operatorId()).isEqualTo(OPERATOR_ID);
            assertThat(event.operatorName()).isEqualTo("发布人");
            assertThat(event.priority()).isEqualTo("URGENT");
            assertThat(event.recipientUserIds()).containsExactly(1L, 2L, 3L);
            assertThat(event.contentPreview()).endsWith("…");
            assertThat(event.contentPreview().codePointCount(0, event.contentPreview().length())).isLessThanOrEqualTo(161);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void publishRejectsNonDraftAndInvalidOperator() {
        when(recipientMapper.selectActiveUserById(OPERATOR_ID)).thenReturn(operator());
        Announcement published = announcement(NOTICE_ID, "PUBLISHED");
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(published);

        assertConflict(() -> service.publish(NOTICE_ID, OPERATOR_ID));
        verify(announcementMapper, never()).publishDraft(anyLong(), anyLong(), any(LocalDateTime.class));
        verify(eventPublisher, never()).publishEvent(any());

        when(announcementMapper.selectActiveById(102L)).thenReturn(announcement(102L, "DRAFT"));
        when(announcementMapper.publishDraft(eq(102L), eq(OPERATOR_ID), any(LocalDateTime.class))).thenReturn(0);
        assertConflict(() -> service.publish(102L, OPERATOR_ID));

        when(recipientMapper.selectActiveUserById(99L)).thenReturn(null);
        assertThatThrownBy(() -> service.publish(102L, 99L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(ResultCode.UNAUTHORIZED);
    }

    @Test
    void publishIsolatesEventPublisherFailure() {
        when(recipientMapper.selectActiveUserById(OPERATOR_ID)).thenReturn(operator());
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(announcement(NOTICE_ID, "DRAFT"));
        when(announcementMapper.publishDraft(eq(NOTICE_ID), eq(OPERATOR_ID), any(LocalDateTime.class))).thenReturn(1);
        when(recipientMapper.selectActiveUserIds()).thenReturn(List.of(1L, 2L));
        org.mockito.Mockito.doThrow(new IllegalStateException("hub down"))
                .when(eventPublisher).publishEvent(any(AnnouncementPublishedEvent.class));

        AnnouncementDetail detail = service.publish(NOTICE_ID, OPERATOR_ID);

        assertThat(detail.status()).isEqualTo("PUBLISHED");
    }

    @Test
    void withdrawsPublishedAnnouncementAndValidatesState() {
        Announcement published = announcement(NOTICE_ID, "PUBLISHED");
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(published);
        when(announcementMapper.withdrawPublished(eq(NOTICE_ID), eq(OPERATOR_ID), eq("内容过期"), any(LocalDateTime.class)))
                .thenReturn(1);
        AnnouncementRead read = new AnnouncementRead();
        read.setNoticeId(NOTICE_ID);
        read.setUserId(OPERATOR_ID);
        read.setReadAt(NOW.minusHours(1));
        when(readMapper.selectByNoticeAndUser(NOTICE_ID, OPERATOR_ID)).thenReturn(read);

        AnnouncementDetail detail = service.withdraw(NOTICE_ID, " 内容过期 ", OPERATOR_ID);

        assertThat(detail.status()).isEqualTo("WITHDRAWN");
        assertThat(detail.withdrawnAt()).isNotNull();
        assertThat(detail.withdrawnBy()).isEqualTo(OPERATOR_ID);
        assertThat(detail.withdrawReason()).isEqualTo("内容过期");
        assertThat(detail.read()).isTrue();

        assertValidation(() -> service.withdraw(NOTICE_ID, "原".repeat(201), OPERATOR_ID));
        Announcement draft = announcement(102L, "DRAFT");
        when(announcementMapper.selectActiveById(102L)).thenReturn(draft);
        assertConflict(() -> service.withdraw(102L, null, OPERATOR_ID));
    }

    @Test
    void deletesOnlyDraft() {
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(announcement(NOTICE_ID, "DRAFT"));
        when(announcementMapper.softDeleteDraft(eq(NOTICE_ID), eq(OPERATOR_ID), any(LocalDateTime.class))).thenReturn(1);

        service.delete(NOTICE_ID, OPERATOR_ID);

        verify(announcementMapper).softDeleteDraft(eq(NOTICE_ID), eq(OPERATOR_ID), any(LocalDateTime.class));

        when(announcementMapper.selectActiveById(102L)).thenReturn(announcement(102L, "PUBLISHED"));
        assertConflict(() -> service.delete(102L, OPERATOR_ID));

        when(announcementMapper.selectActiveById(999L)).thenReturn(null);
        assertThatThrownBy(() -> service.delete(999L, OPERATOR_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(ResultCode.NOT_FOUND);
    }

    @Test
    void publishedPageMapsReadFlagsAndFallbackSummary() {
        Announcement first = announcement(NOTICE_ID, "PUBLISHED");
        first.setSummary(null);
        first.setContent("这是一条很长的公告正文。".repeat(20));
        Announcement second = announcement(102L, "PUBLISHED");
        second.setSummary("存储摘要");
        stubPublishedPage(List.of(first, second), 2L);
        AnnouncementRead read = new AnnouncementRead();
        read.setNoticeId(102L);
        read.setUserId(READER_ID);
        read.setReadAt(NOW);
        when(readMapper.selectByUserAndNoticeIds(eq(READER_ID), anyList())).thenReturn(List.of(read));

        PageResult<AnnouncementSummary> result = service.pagePublished(
                1, 10, "POLICY", "IMPORTANT", "UNREAD", " 安全 ", READER_ID);

        assertThat(result.total()).isEqualTo(2);
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(10);
        assertThat(result.records()).hasSize(2);
        AnnouncementSummary item = result.records().get(0);
        assertThat(item.read()).isFalse();
        assertThat(item.readAt()).isNull();
        assertThat(item.summary()).endsWith("…");
        assertThat(item.summary().codePointCount(0, item.summary().length())).isLessThanOrEqualTo(121);
        AnnouncementSummary secondItem = result.records().get(1);
        assertThat(secondItem.read()).isTrue();
        assertThat(secondItem.readAt()).isEqualTo(NOW.atZone(java.time.ZoneId.systemDefault()).toInstant());

        ArgumentCaptor<Page<Announcement>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        verify(announcementMapper).selectPublishedPage(
                pageCaptor.capture(), eq(READER_ID), eq("POLICY"), eq("IMPORTANT"), eq("UNREAD"), eq("安全"));
        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(1);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(10);
    }

    @Test
    void publishedPageValidatesFiltersAndPaging() {
        assertValidation(() -> service.pagePublished(0, 10, null, null, null, null, READER_ID));
        assertValidation(() -> service.pagePublished(1, 101, null, null, null, null, READER_ID));
        assertValidation(() -> service.pagePublished(1, 10, "BAD", null, null, null, READER_ID));
        assertValidation(() -> service.pagePublished(1, 10, null, "BAD", null, null, READER_ID));
        assertValidation(() -> service.pagePublished(1, 10, null, null, "BAD", null, READER_ID));
        assertValidation(() -> service.pagePublished(1, 10, null, null, null, "字".repeat(65), READER_ID));
        verify(announcementMapper, never()).selectPublishedPage(any(), any(), any(), any(), any(), any());
    }

    @Test
    void detailHidesDraftUnlessManagerAndReturnsReadState() {
        Announcement draft = announcement(NOTICE_ID, "DRAFT");
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(draft);

        assertThatThrownBy(() -> service.detail(NOTICE_ID, READER_ID, false))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(ResultCode.NOT_FOUND);
        AnnouncementDetail managerView = service.detail(NOTICE_ID, READER_ID, true);
        assertThat(managerView.status()).isEqualTo("DRAFT");
        assertThat(managerView.read()).isFalse();

        Announcement published = announcement(102L, "PUBLISHED");
        when(announcementMapper.selectActiveById(102L)).thenReturn(published);
        AnnouncementRead read = new AnnouncementRead();
        read.setNoticeId(102L);
        read.setUserId(READER_ID);
        read.setReadAt(NOW);
        when(readMapper.selectByNoticeAndUser(102L, READER_ID)).thenReturn(read);

        AnnouncementDetail readerView = service.detail(102L, READER_ID, false);
        assertThat(readerView.read()).isTrue();
        assertThat(readerView.readAt()).isNotNull();
    }

    @Test
    void markReadIsIdempotentAndRejectsNonPublished() {
        Announcement published = announcement(NOTICE_ID, "PUBLISHED");
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(published);
        when(readMapper.selectByNoticeAndUser(NOTICE_ID, READER_ID)).thenReturn(null);
        when(readMapper.insertIgnore(eq(NOTICE_ID), eq(READER_ID), any(LocalDateTime.class))).thenReturn(1);

        AnnouncementReadResult first = service.markRead(NOTICE_ID, READER_ID);
        assertThat(first.noticeId()).isEqualTo(NOTICE_ID);
        assertThat(first.alreadyRead()).isFalse();
        assertThat(first.readAt()).isNotNull();

        AnnouncementRead existing = new AnnouncementRead();
        existing.setNoticeId(NOTICE_ID);
        existing.setUserId(READER_ID);
        existing.setReadAt(NOW.minusMinutes(5));
        when(readMapper.selectByNoticeAndUser(NOTICE_ID, READER_ID)).thenReturn(existing);
        AnnouncementReadResult second = service.markRead(NOTICE_ID, READER_ID);
        assertThat(second.alreadyRead()).isTrue();
        assertThat(second.readAt()).isEqualTo(NOW.minusMinutes(5).atZone(java.time.ZoneId.systemDefault()).toInstant());

        when(readMapper.selectByNoticeAndUser(102L, READER_ID)).thenReturn(null);
        when(announcementMapper.selectActiveById(102L)).thenReturn(announcement(102L, "PUBLISHED"));
        when(readMapper.insertIgnore(eq(102L), eq(READER_ID), any(LocalDateTime.class))).thenReturn(0);
        AnnouncementRead raced = new AnnouncementRead();
        raced.setNoticeId(102L);
        raced.setUserId(READER_ID);
        raced.setReadAt(NOW);
        when(readMapper.selectByNoticeAndUser(102L, READER_ID)).thenReturn(raced);
        assertThat(service.markRead(102L, READER_ID).alreadyRead()).isTrue();

        when(announcementMapper.selectActiveById(103L)).thenReturn(announcement(103L, "DRAFT"));
        assertConflict(() -> service.markRead(103L, READER_ID));
    }

    @Test
    void markAllReadReturnsInsertedCount() {
        when(readMapper.insertMissingForPublished(eq(READER_ID), any(LocalDateTime.class))).thenReturn(3);

        AnnouncementReadAllResult result = service.markAllRead(READER_ID);

        assertThat(result.markedCount()).isEqualTo(3);
        assertThat(result.unreadCount()).isZero();
    }

    @Test
    void overviewComputesUnreadAndClampsCounts() {
        AnnouncementOverviewRow row = new AnnouncementOverviewRow();
        row.setPublishedCount(5L);
        row.setReadCount(2L);
        row.setUrgentUnreadCount(1L);
        when(recipientMapper.selectUserOverview(READER_ID)).thenReturn(row);

        AnnouncementOverview overview = service.overview(READER_ID);
        assertThat(overview.publishedCount()).isEqualTo(5);
        assertThat(overview.readCount()).isEqualTo(2);
        assertThat(overview.unreadCount()).isEqualTo(3);
        assertThat(overview.urgentUnreadCount()).isEqualTo(1);

        row.setReadCount(9L);
        assertThat(service.overview(READER_ID).readCount()).isEqualTo(5);
        assertThat(service.overview(READER_ID).unreadCount()).isZero();

        when(recipientMapper.selectUserOverview(READER_ID)).thenReturn(null);
        assertThat(service.overview(READER_ID)).isEqualTo(new AnnouncementOverview(0, 0, 0, 0));
    }

    @Test
    void managePageComputesReadCountersAndRate() {
        Announcement published = announcement(NOTICE_ID, "PUBLISHED");
        published.setPinned(1);
        Announcement draft = announcement(102L, "DRAFT");
        stubManagePage(List.of(published, draft), 2L);
        when(recipientMapper.countActiveUsers()).thenReturn(4);
        AnnouncementReadCount count = new AnnouncementReadCount();
        count.setNoticeId(NOTICE_ID);
        count.setReadCount(2L);
        when(announcementMapper.selectReadCounts(anyList())).thenReturn(List.of(count));

        PageResult<AnnouncementManageSummary> result = service.managePage(1, 10, "PUBLISHED", "POLICY", "IMPORTANT", "安全");

        assertThat(result.total()).isEqualTo(2);
        AnnouncementManageSummary first = result.records().get(0);
        assertThat(first.pinned()).isTrue();
        assertThat(first.totalRecipients()).isEqualTo(4);
        assertThat(first.readCount()).isEqualTo(2);
        assertThat(first.unreadCount()).isEqualTo(2);
        assertThat(first.readRate()).isEqualByComparingTo(new BigDecimal("50.00"));
        AnnouncementManageSummary second = result.records().get(1);
        assertThat(second.readCount()).isZero();
        assertThat(second.unreadCount()).isEqualTo(4);
        assertThat(second.readRate()).isEqualByComparingTo(new BigDecimal("0.00"));

        verify(announcementMapper).selectManagePage(any(), eq("PUBLISHED"), eq("POLICY"), eq("IMPORTANT"), eq("安全"));
    }

    @Test
    void manageStatsHandlesZeroRecipientsAndDraftConflict() {
        when(recipientMapper.countActiveUsers()).thenReturn(0);
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(announcement(NOTICE_ID, "PUBLISHED"));

        AnnouncementStats stats = service.stats(NOTICE_ID);

        assertThat(stats.totalRecipients()).isZero();
        assertThat(stats.readCount()).isZero();
        assertThat(stats.unreadCount()).isZero();
        assertThat(stats.readRate()).isEqualByComparingTo(new BigDecimal("0.00"));

        when(announcementMapper.selectActiveById(102L)).thenReturn(announcement(102L, "DRAFT"));
        assertConflict(() -> service.stats(102L));
        assertConflict(() -> service.recipients(102L, 1, 20, "ALL", null));
    }

    @Test
    void statsComputesRateAndRecipientsMapRows() {
        when(announcementMapper.selectActiveById(NOTICE_ID)).thenReturn(announcement(NOTICE_ID, "PUBLISHED"));
        when(recipientMapper.countActiveUsers()).thenReturn(3);
        AnnouncementReadCount count = new AnnouncementReadCount();
        count.setNoticeId(NOTICE_ID);
        count.setReadCount(2L);
        when(announcementMapper.selectReadCounts(List.of(NOTICE_ID))).thenReturn(List.of(count));

        AnnouncementStats stats = service.stats(NOTICE_ID);
        assertThat(stats.totalRecipients()).isEqualTo(3);
        assertThat(stats.readCount()).isEqualTo(2);
        assertThat(stats.unreadCount()).isEqualTo(1);
        assertThat(stats.readRate()).isEqualByComparingTo(new BigDecimal("66.67"));

        AnnouncementRecipientRow readRow = new AnnouncementRecipientRow();
        readRow.setUserId(READER_ID);
        readRow.setUsername("it_ann_reader");
        readRow.setRealName("读者");
        readRow.setDeptName("公告测试部");
        readRow.setReadFlag(1);
        readRow.setReadAt(NOW);
        AnnouncementRecipientRow unreadRow = new AnnouncementRecipientRow();
        unreadRow.setUserId(3L);
        unreadRow.setUsername("it_ann_unread");
        unreadRow.setRealName("未读同事");
        unreadRow.setReadFlag(0);
        when(recipientMapper.selectRecipientPage(any(), eq(NOTICE_ID), eq("ALL"), eq("张")))
                .thenAnswer(invocation -> {
                    Page<AnnouncementRecipientRow> page = invocation.getArgument(0);
                    page.setTotal(2);
                    page.setRecords(List.of(readRow, unreadRow));
                    return page;
                });

        PageResult<AnnouncementRecipient> recipients = service.recipients(NOTICE_ID, 1, 20, "ALL", " 张 ");
        assertThat(recipients.total()).isEqualTo(2);
        AnnouncementRecipient first = recipients.records().get(0);
        assertThat(first.read()).isTrue();
        assertThat(first.readAt()).isNotNull();
        assertThat(first.deptName()).isEqualTo("公告测试部");
        AnnouncementRecipient second = recipients.records().get(1);
        assertThat(second.read()).isFalse();
        assertThat(second.readAt()).isNull();

        assertValidation(() -> service.recipients(NOTICE_ID, 1, 20, "BAD", null));
    }

    // ---------------------------------------------------------------------
    // helpers
    // ---------------------------------------------------------------------

    private void stubPublishedPage(List<Announcement> rows, long total) {
        when(announcementMapper.selectPublishedPage(any(), any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    Page<Announcement> page = invocation.getArgument(0);
                    page.setTotal(total);
                    page.setRecords(rows);
                    return page;
                });
    }

    private void stubManagePage(List<Announcement> rows, long total) {
        when(announcementMapper.selectManagePage(any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    Page<Announcement> page = invocation.getArgument(0);
                    page.setTotal(total);
                    page.setRecords(rows);
                    return page;
                });
    }

    private static AnnouncementUserRow operator() {
        AnnouncementUserRow row = new AnnouncementUserRow();
        row.setUserId(OPERATOR_ID);
        row.setUsername("it_ann_manager");
        row.setRealName("发布人");
        row.setDeptId(19000L);
        row.setDeptName("公告测试部");
        return row;
    }

    private static Announcement announcement(Long id, String status) {
        Announcement announcement = new Announcement();
        announcement.setId(id);
        announcement.setNoticeNo("AN-20261225-ABCDEF12");
        announcement.setTitle("关于元旦放假安排的通知");
        announcement.setCategory("NOTICE");
        announcement.setPriority("NORMAL");
        announcement.setPinned(0);
        announcement.setSummary("放假安排摘要");
        announcement.setContent("放假安排正文");
        announcement.setStatus(status);
        announcement.setPublisherId(OPERATOR_ID);
        announcement.setPublisherName("发布人");
        announcement.setPublishedAt("DRAFT".equals(status) ? null : NOW.minusHours(1));
        announcement.setDeleted(0);
        announcement.setCreatedBy(OPERATOR_ID);
        announcement.setUpdatedBy(OPERATOR_ID);
        announcement.setCreatedAt(NOW.minusHours(2));
        announcement.setUpdatedAt(NOW.minusHours(1));
        return announcement;
    }

    private static void assertValidation(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(ResultCode.VALIDATION_ERROR);
    }

    private static void assertConflict(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(ResultCode.CONFLICT);
    }
}