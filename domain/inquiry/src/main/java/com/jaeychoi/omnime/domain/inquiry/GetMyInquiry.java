package com.jaeychoi.omnime.domain.inquiry;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 내 문의 한 건을 연다. <b>열면 그때까지 온 답과 중간 안내를 읽은 것이다</b> — 문의함과 설정의 점이 이것으로 사라진다. 그 뒤에 새 안내나
 * 답이 오면 다시 점이 켜진다.
 *
 * <p>읽은 때는 <b>읽기 전에</b> 잡는다. 읽는 사이에 들어온 안내가 이번에 보이지 않았는데 읽은 것으로 묻히지 않게 한다.
 */
@RequiredArgsConstructor
public class GetMyInquiry {

    private final InquiryInbox inbox;
    private final Clock clock;

    public InquiryDetail open(UUID userId, UUID inquiryId) {
        Instant openedAt = clock.instant();
        InquiryDetail inquiry =
                inbox.findOwn(userId, inquiryId).orElseThrow(() -> new InquiryNotFoundException(inquiryId));
        inbox.markSeen(userId, inquiryId, openedAt);
        return inquiry;
    }
}
