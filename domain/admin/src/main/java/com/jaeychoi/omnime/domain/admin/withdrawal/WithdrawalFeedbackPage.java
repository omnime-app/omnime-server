package com.jaeychoi.omnime.domain.admin.withdrawal;

import java.util.List;

/**
 * 기간 안의 탈퇴 사유. {@code counts}는 기간 전체를 센 것이라 페이지를 넘겨도 같다 — 사유 다섯 개가 늘 다 있고 없는 사유는 0이다.
 * {@code total}은 그 합이다. 세는 일은 서버가 한다 — 화면이 더하지 않는다. {@code items}는 새것부터이고, 더 있으면
 * {@code nextCursor}를 다음 요청의 {@code cursor}로 넘긴다.
 *
 * @param nextCursor 마지막 페이지면 비어 있다({@code null})
 */
public record WithdrawalFeedbackPage(
        List<WithdrawalReasonCount> counts, long total, List<WithdrawalFeedbackSummary> items, String nextCursor) {

    public WithdrawalFeedbackPage {
        counts = List.copyOf(counts);
        items = List.copyOf(items);
    }
}
