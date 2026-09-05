package com.jaeychoi.omnime.domain.inquiry;

import java.time.Instant;
import java.util.UUID;

/**
 * 사용자가 접수한 문의 한 건. {@code contactEmail}은 답변받을 주소로, 없으면 {@code null}이다(가입
 * 이메일이 아닌 별도 연락처를 원하는 경우를 위한 선택 항목).
 *
 * <p>답변 세 칸({@code answer}, {@code answeredAt}, {@code answeredBy})은 <b>한 덩어리로 함께
 * 채워지거나 함께 비어 있다.</b> 답변을 적는 것은 관리 콘솔이고 그 경로는 {@code domain:admin}에
 * 있다 — 도메인 모듈끼리 의존하지 않으므로 누가 답했는지는 여기서 관리자 id로만 들고 있고, 그것을
 * 사람이 읽을 이름으로 푸는 일은 콘솔 쪽 조회가 한다. 이 record가 세 칸을 함께 들고 있는 이유는
 * 접수 한 건이 곧 표의 한 행이고, 행의 일부만 아는 모델을 두면 저장이 나머지를 지우기 때문이다.
 */
public record Inquiry(
        UUID id,
        UUID userId,
        InquiryCategory category,
        String title,
        String content,
        String contactEmail,
        InquiryStatus status,
        String answer,
        Instant answeredAt,
        UUID answeredBy) {

    public static Inquiry receive(
            UUID userId, InquiryCategory category, String title, String content, String contactEmail) {
        return new Inquiry(
                UUID.randomUUID(),
                userId,
                category,
                title,
                content,
                contactEmail,
                InquiryStatus.RECEIVED,
                null,
                null,
                null);
    }

    /** 아직 답을 받지 못한 문의인가. 상태와 답변 본문이 어긋날 수 없도록 판단을 한 자리에 둔다. */
    public boolean isAnswered() {
        return status == InquiryStatus.ANSWERED;
    }
}
