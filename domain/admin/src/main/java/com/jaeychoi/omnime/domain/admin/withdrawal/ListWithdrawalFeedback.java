package com.jaeychoi.omnime.domain.admin.withdrawal;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/**
 * 운영 콘솔의 탈퇴 사유 — 기간 안의 사유별 수와, 줄을 새것부터 커서로 넘긴다.
 *
 * <p><b>사유 다섯 개를 늘 다 싣는다.</b> 저장소는 있는 사유만 세므로 없는 사유를 0으로 채운다 — 빠진 막대는 "0"이 아니라 "모름"으로
 * 읽힌다. 사유 목록은 {@code domain:user}의 것이고 이 모듈은 그것을 모르므로 조립하는 쪽이 넘긴다.
 *
 * <p><b>글을 싣지 않으므로 감사 로그를 남기지 않는다.</b> 글은 상세({@link GetWithdrawalFeedback})에서만 읽고 거기서 남긴다.
 *
 * <p>커서는 마지막 줄의 탈퇴 시각과 id다. 읽을 수 없는 커서는 없는 것으로 본다 — 첫 페이지가 나갈 뿐이다(회원 활동과 같다).
 */
@RequiredArgsConstructor
public class ListWithdrawalFeedback {

    public static final int MAX_PAGE_SIZE = 50;

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final String SEPARATOR = "|";

    private final AdminWithdrawalFeedbackRepository feedbacks;
    private final List<String> reasons;

    public WithdrawalFeedbackPage list(MetricWindow window, String cursor, Integer limit) {
        int size = pageSize(limit);
        Map<String, Long> counted = feedbacks.countByReason(window);
        List<WithdrawalReasonCount> counts = reasons.stream()
                .map(reason -> new WithdrawalReasonCount(reason, counted.getOrDefault(reason, 0L)))
                .toList();
        List<WithdrawalFeedbackSummary> found = feedbacks.findPage(window, decode(cursor), size + 1);
        boolean hasNext = found.size() > size;
        List<WithdrawalFeedbackSummary> items = hasNext ? found.subList(0, size) : found;
        long total = counts.stream().mapToLong(WithdrawalReasonCount::count).sum();
        return new WithdrawalFeedbackPage(counts, total, items, hasNext ? encode(items.getLast()) : null);
    }

    /** 회원 상세에 싣는 가장 최근 탈퇴 사유. 글은 싣지 않는다. */
    public Optional<WithdrawalFeedbackSummary> latestOf(UUID userId) {
        return feedbacks.findLatestOf(userId);
    }

    private static int pageSize(Integer requested) {
        if (requested != null && requested < 1) {
            throw new PageRequest.InvalidPageRequestException("limit must be at least 1: " + requested);
        }
        return requested == null ? DEFAULT_PAGE_SIZE : Math.min(requested, MAX_PAGE_SIZE);
    }

    static String encode(WithdrawalFeedbackSummary last) {
        String raw = last.withdrawnAt().toString() + SEPARATOR + last.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    static Optional<AdminWithdrawalFeedbackRepository.Position> decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return Optional.empty();
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int separator = raw.indexOf(SEPARATOR);
            if (separator <= 0) {
                return Optional.empty();
            }
            return Optional.of(new AdminWithdrawalFeedbackRepository.Position(
                    Instant.parse(raw.substring(0, separator)), UUID.fromString(raw.substring(separator + 1))));
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
    }
}
