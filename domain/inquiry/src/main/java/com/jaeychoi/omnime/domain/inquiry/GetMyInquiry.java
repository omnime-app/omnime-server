package com.jaeychoi.omnime.domain.inquiry;

import java.time.Clock;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 내 문의 한 건을 연다. <b>답이 온 문의를 열면 그 답을 읽은 것이다</b> — 문의함과 설정의 점(읽지 않은 답)이 이것으로 사라진다. 답이 오기 전에
 * 연 것은 읽은 것이 아니다. 답이 오면 다시 점이 켜져야 한다.
 *
 * <p>돌려주는 값은 읽음을 적기 전에 읽은 것이다. 응답에는 읽음 칸이 없어 달라질 것이 없다.
 */
@RequiredArgsConstructor
public class GetMyInquiry {

    private final InquiryInbox inbox;
    private final Clock clock;

    public InquiryDetail open(UUID userId, UUID inquiryId) {
        InquiryDetail inquiry =
                inbox.findOwn(userId, inquiryId).orElseThrow(() -> new InquiryNotFoundException(inquiryId));
        if (inquiry.answerUnseen()) {
            inbox.markAnswerSeen(userId, inquiryId, clock.instant());
        }
        return inquiry;
    }
}
