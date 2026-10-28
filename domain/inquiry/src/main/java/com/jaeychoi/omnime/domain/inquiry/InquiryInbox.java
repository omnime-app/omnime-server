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
 *
 * <p><b>읽지 않음</b>은 운영자가 마지막으로 말한 때(답한 때 또는 마지막 중간 안내)가 마지막으로 연 때보다 뒤인 것이다. 한 번도 열지 않았으면
 * 말이 하나라도 있을 때 읽지 않음이다.
 */
public interface InquiryInbox {

    /**
     * 새것부터. 커서는 {@code (created_at, id)}이고 읽을 수 없는 커서는 첫 페이지로 본다.
     *
     * <p>{@code limit}은 호출자가 이미 상한을 씌운 값이다.
     */
    CursorPage<InquirySummary> findPage(UUID userId, String cursor, int limit);

    /** 내 문의가 아니면 비어 있다 — 없는 것과 구분하지 않는다. 중간 안내까지 싣는다. */
    Optional<InquiryDetail> findOwn(UUID userId, UUID inquiryId);

    /** 내 문의를 연 때를 적는다. 답이 오기 전에도 적는다. 늦게 도착한 쓰기가 더 이른 때로 되돌리지 않는다. */
    void markSeen(UUID userId, UUID inquiryId, Instant seenAt);

    /** 마지막으로 연 뒤에 답이나 중간 안내가 온 내 문의 수. */
    long countUnread(UUID userId);
}
