package com.jaeychoi.omnime.domain.inquiry;

import java.time.Instant;
import java.util.UUID;

/**
 * 내 문의 한 건. <b>누가 답했는지와 답장 받을 주소는 싣지 않는다</b> — 답은 "Omnime의 답변"이고, 연락처는 내가 적은 값이라 다시 보여 줄
 * 까닭이 없다. 처음부터 읽지 않으면 위쪽에서 흘릴 자리도 없다.
 *
 * @param answer 아직 답이 없으면 {@code null}
 * @param answerSeenAt 답을 처음 열어 본 때. 답이 없거나 아직 열지 않았으면 {@code null}이다(응답에는 싣지 않는다)
 */
public record InquiryDetail(
        UUID id,
        InquiryCategory category,
        String title,
        String content,
        InquiryStatus status,
        Instant createdAt,
        String answer,
        Instant answeredAt,
        Instant answerSeenAt) {

    /** 답이 왔는데 아직 열어 보지 않았다. 이 상세를 여는 것이 곧 읽은 것이다. */
    public boolean answerUnseen() {
        return status == InquiryStatus.ANSWERED && answerSeenAt == null;
    }
}
