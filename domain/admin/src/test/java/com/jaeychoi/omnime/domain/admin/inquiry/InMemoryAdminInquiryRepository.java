package com.jaeychoi.omnime.domain.admin.inquiry;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 답변 조건을 <b>쓰기 자체에 붙인</b> 어댑터의 대역. 조건을 여기서도 지키는 이유는, 그러지 않으면
 * 유스케이스 시험이 "실제 구현은 막아 주겠지"를 전제로 도는 것이 되기 때문이다.
 *
 * <p>목록은 접수 시각 역순으로만 정렬한다. 커서 해석은 실제 SQL의 몫이라 여기서는 흉내 내지 않고,
 * 페이지 크기 상한처럼 <b>유스케이스가 정하는 것</b>만 그대로 받아 기록한다.
 */
class InMemoryAdminInquiryRepository implements AdminInquiryRepository {

    private final Map<UUID, AdminInquiryDetail> stored = new LinkedHashMap<>();

    /** 유스케이스가 넘긴 페이지 크기. 상한이 실제로 걸렸는지 보는 자리다. */
    private int lastLimit;

    private String lastStatus;

    /** 답변이 나가는 순간 다른 관리자가 먼저 답한 상황을 만든다. */
    private boolean answeredByAnotherAdminMidway;

    void store(AdminInquiryDetail detail) {
        stored.put(detail.id(), detail);
    }

    void answeredByAnotherAdminMidway() {
        answeredByAnotherAdminMidway = true;
    }

    int lastLimit() {
        return lastLimit;
    }

    String lastStatus() {
        return lastStatus;
    }

    @Override
    public CursorPage<AdminInquirySummary> findPage(String status, String cursor, int limit) {
        lastLimit = limit;
        lastStatus = status;

        List<AdminInquirySummary> rows = new ArrayList<>(stored.values().stream()
                .filter(detail -> status == null || status.equals(detail.status()))
                .sorted(Comparator.comparing(AdminInquiryDetail::createdAt).reversed())
                .map(InMemoryAdminInquiryRepository::summarize)
                .toList());
        boolean hasNext = rows.size() > limit;
        List<AdminInquirySummary> content = hasNext ? rows.subList(0, limit) : rows;
        return new CursorPage<>(content, hasNext ? "next" : null, hasNext);
    }

    @Override
    public Optional<AdminInquiryDetail> findDetail(UUID inquiryId) {
        return Optional.ofNullable(stored.get(inquiryId));
    }

    @Override
    public boolean answerIfUnanswered(
            UUID inquiryId, String answer, UUID answeredBy, Instant answeredAt, InquiryAnswerOrigin origin) {
        AdminInquiryDetail before = stored.get(inquiryId);
        if (before == null || before.answer() != null || answeredByAnotherAdminMidway) {
            return false;
        }
        stored.put(
                inquiryId,
                new AdminInquiryDetail(
                        before.id(),
                        before.category(),
                        before.title(),
                        before.content(),
                        before.contactEmail(),
                        "ANSWERED",
                        before.createdAt(),
                        answer,
                        answeredAt,
                        answeredBy == null ? null : "operator@omnime.test",
                        before.userId(),
                        before.userNickname()));
        return true;
    }

    private static AdminInquirySummary summarize(AdminInquiryDetail detail) {
        return new AdminInquirySummary(
                detail.id(),
                detail.category(),
                detail.title(),
                detail.status(),
                detail.createdAt(),
                detail.answeredAt(),
                detail.userNickname());
    }
}
