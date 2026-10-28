package com.jaeychoi.omnime.domain.inquiry;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 내 문의 한 건. <b>누가 답했는지와 답장 받을 주소는 싣지 않는다</b> — 답은 "Omnime의 답변"이고, 연락처는 내가 적은 값이라 다시 보여 줄
 * 까닭이 없다. 처음부터 읽지 않으면 위쪽에서 흘릴 자리도 없다.
 *
 * @param answer 아직 답이 없으면 {@code null}
 * @param notes 답 전에 받은 중간 안내, 오래된 것부터. 없으면 빈 목록
 * @param answeredDirectly 사람을 거치지 않고 바로 답했다(자동 답). 답이 없으면 {@code false}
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
        List<InquiryNote> notes,
        boolean answeredDirectly) {

    public InquiryDetail {
        notes = notes == null ? List.of() : List.copyOf(notes);
    }
}
