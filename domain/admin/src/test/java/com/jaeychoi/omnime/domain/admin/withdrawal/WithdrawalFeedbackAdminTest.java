package com.jaeychoi.omnime.domain.admin.withdrawal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 운영 콘솔의 탈퇴 사유. 사유 다섯 개가 0까지 다 실리는지, 넘기기가 빠짐없이 이어지는지, 글을 읽은 순간만 감사 로그에 남는지를 고정한다.
 */
class WithdrawalFeedbackAdminTest {

    private static final Instant NOW = Instant.parse("2026-10-10T00:00:00Z");
    private static final MetricWindow WINDOW = new MetricWindow(NOW.minusSeconds(86400L * 30), NOW);
    private static final List<String> REASONS =
            List.of("NOT_USING", "INCONVENIENT", "MISSING_FEATURE", "SWITCHING_APP", "OTHER");

    private final InMemoryFeedbacks feedbacks = new InMemoryFeedbacks();
    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final ListWithdrawalFeedback list = new ListWithdrawalFeedback(feedbacks, REASONS);
    private final GetWithdrawalFeedback get =
            new GetWithdrawalFeedback(feedbacks, new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC)));
    private final UUID adminId = UUID.randomUUID();

    @Test
    void countsCarryAllFiveReasonsIncludingZerosAndTheirTotal() {
        feedbacks.add("NOT_USING", null, NOW.minusSeconds(10));
        feedbacks.add("NOT_USING", null, NOW.minusSeconds(20));
        feedbacks.add("OTHER", "알림이 너무 많아요", NOW.minusSeconds(30));

        WithdrawalFeedbackPage page = list.list(WINDOW, null, null);

        assertThat(page.counts())
                .containsExactly(
                        new WithdrawalReasonCount("NOT_USING", 2),
                        new WithdrawalReasonCount("INCONVENIENT", 0),
                        new WithdrawalReasonCount("MISSING_FEATURE", 0),
                        new WithdrawalReasonCount("SWITCHING_APP", 0),
                        new WithdrawalReasonCount("OTHER", 1));
        assertThat(page.total()).isEqualTo(3);
    }

    @Test
    void anEmptyRangeStillListsEveryReasonAtZero() {
        WithdrawalFeedbackPage page = list.list(WINDOW, null, null);

        assertThat(page.counts()).extracting(WithdrawalReasonCount::reason).containsExactlyElementsOf(REASONS);
        assertThat(page.counts()).allSatisfy(count -> assertThat(count.count()).isZero());
        assertThat(page.total()).isZero();
        assertThat(page.items()).isEmpty();
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void pagesNewestFirstWithoutGapsOrRepeats() {
        for (int i = 0; i < 5; i++) {
            feedbacks.add("INCONVENIENT", null, NOW.minusSeconds(100L * (i + 1)));
        }

        WithdrawalFeedbackPage first = list.list(WINDOW, null, 2);
        WithdrawalFeedbackPage second = list.list(WINDOW, first.nextCursor(), 2);
        WithdrawalFeedbackPage last = list.list(WINDOW, second.nextCursor(), 2);

        List<Instant> seen = new ArrayList<>();
        for (WithdrawalFeedbackPage page : List.of(first, second, last)) {
            page.items().forEach(item -> seen.add(item.withdrawnAt()));
        }
        assertThat(seen).hasSize(5).isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(last.nextCursor()).isNull();
        assertThat(first.total()).as("페이지를 넘겨도 수는 기간 전체다").isEqualTo(5);
    }

    @Test
    void listingDoesNotLeaveAnAuditEntry() {
        feedbacks.add("OTHER", "알림이 너무 많아요", NOW.minusSeconds(10));

        list.list(WINDOW, null, null);

        assertThat(logs.appended()).isEmpty();
    }

    @Test
    void openingOneRecordsTheReadAndReturnsTheText() {
        UUID id = feedbacks.add("OTHER", "알림이 너무 많아요", NOW.minusSeconds(10));

        assertThat(get.byId(adminId, id, "203.0.113.7").detail()).isEqualTo("알림이 너무 많아요");
        assertThat(logs.appended())
                .singleElement()
                .extracting(AdminAuditLog::action, AdminAuditLog::targetType, AdminAuditLog::targetId)
                .containsExactly(AdminAuditAction.VIEW_WITHDRAWAL_FEEDBACK, "withdrawal_feedback", id);
    }

    @Test
    void aMissIsNotRecordedAsARead() {
        assertThatThrownBy(() -> get.byId(adminId, UUID.randomUUID(), "203.0.113.7"))
                .isInstanceOf(WithdrawalFeedbackNotFoundException.class);

        assertThat(logs.appended()).isEmpty();
    }

    @Test
    void aLimitBelowOneIsRejected() {
        assertThatThrownBy(() -> list.list(WINDOW, null, 0))
                .isInstanceOf(com.jaeychoi.omnime.support.common.PageRequest.InvalidPageRequestException.class);
    }

    /** 실제 표처럼 목록·최근 줄은 글 대신 있는지만 돌려준다. */
    private static final class InMemoryFeedbacks implements AdminWithdrawalFeedbackRepository {

        private final List<AdminWithdrawalFeedback> rows = new ArrayList<>();

        UUID add(String reason, String detail, Instant withdrawnAt) {
            UUID id = UUID.randomUUID();
            rows.add(new AdminWithdrawalFeedback(id, UUID.randomUUID(), reason, detail, 3, withdrawnAt, null));
            return id;
        }

        @Override
        public Map<String, Long> countByReason(MetricWindow window) {
            Map<String, Long> counts = new HashMap<>();
            inWindow(window).forEach(row -> counts.merge(row.reason(), 1L, Long::sum));
            return counts;
        }

        @Override
        public List<WithdrawalFeedbackSummary> findPage(MetricWindow window, Optional<Position> after, int limit) {
            return inWindow(window).stream()
                    .sorted(Comparator.comparing(AdminWithdrawalFeedback::withdrawnAt)
                            .thenComparing(AdminWithdrawalFeedback::id)
                            .reversed())
                    .filter(row -> after.isEmpty()
                            || row.withdrawnAt().isBefore(after.get().withdrawnAt())
                            || (row.withdrawnAt().equals(after.get().withdrawnAt())
                                    && row.id().compareTo(after.get().id()) < 0))
                    .limit(limit)
                    .map(InMemoryFeedbacks::summary)
                    .toList();
        }

        @Override
        public Optional<WithdrawalFeedbackSummary> findLatestOf(UUID userId) {
            return rows.stream()
                    .filter(row -> userId.equals(row.userId()))
                    .max(Comparator.comparing(AdminWithdrawalFeedback::withdrawnAt))
                    .map(InMemoryFeedbacks::summary);
        }

        @Override
        public Optional<AdminWithdrawalFeedback> findById(UUID id) {
            return rows.stream().filter(row -> row.id().equals(id)).findFirst();
        }

        private List<AdminWithdrawalFeedback> inWindow(MetricWindow window) {
            return rows.stream()
                    .filter(row -> !row.withdrawnAt().isBefore(window.from())
                            && row.withdrawnAt().isBefore(window.to()))
                    .toList();
        }

        private static WithdrawalFeedbackSummary summary(AdminWithdrawalFeedback row) {
            return new WithdrawalFeedbackSummary(
                    row.id(),
                    row.userId(),
                    row.reason(),
                    row.detail() != null,
                    row.daysSinceSignup(),
                    row.withdrawnAt(),
                    row.restoredAt());
        }
    }
}
