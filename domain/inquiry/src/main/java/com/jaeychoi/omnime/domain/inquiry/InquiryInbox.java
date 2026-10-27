package com.jaeychoi.omnime.domain.inquiry;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 사용자가 자기 문의와 답을 보는 자리(문의함). 모든 조회는 <b>그 사람의 것만</b> 본다 — 남의 문의는 없는 것과 같다.
 *
 * <p>접수({@link InquiryRepository})와 포트를 나눈 이유는 쓰는 모양이 달라서다. 접수는 애그리거트 한 건을 저장하고, 여기는 화면 모양을
 * 읽고 "읽음" 칸 하나만 쓴다.
 */
public interface InquiryInbox {

    /**
     * 새것부터. 커서는 {@code (created_at, id)}이고 읽을 수 없는 커서는 첫 페이지로 본다.
     *
     * <p>{@code limit}은 호출자가 이미 상한을 씌운 값이다.
     */
    CursorPage<InquirySummary> findPage(UUID userId, String cursor, int limit);

    /** 내 문의가 아니면 비어 있다 — 없는 것과 구분하지 않는다. */
    Optional<InquiryDetail> findOwn(UUID userId, UUID inquiryId);

    /** 답이 있고 아직 읽지 않은 내 문의에만 읽은 때를 적는다. 이미 적혀 있으면 그대로 둔다 — 처음 연 때가 남는다. */
    void markAnswerSeen(UUID userId, UUID inquiryId, Instant seenAt);

    /** 답이 왔는데 아직 열어 보지 않은 내 문의 수. */
    long countUnreadAnswers(UUID userId);
}
