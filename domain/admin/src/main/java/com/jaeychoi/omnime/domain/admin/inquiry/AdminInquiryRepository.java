package com.jaeychoi.omnime.domain.admin.inquiry;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 관리 콘솔이 문의를 훑고 답을 적는 자리. <b>{@code domain:inquiry}의 애그리거트를 읽지 않는다</b> —
 * 여기서 필요한 것은 접수 한 건이 아니라 작성자 닉네임과 답변자 이메일까지 붙인 화면 모양이고,
 * 그것을 도메인 모델 위에서 조립하면 목록 한 장에 조회가 줄 수만큼 붙는다.
 *
 * <p>쓰기는 <b>답변 하나뿐</b>이다. 콘솔이 문의를 고치거나 지울 수 있으면, 사용자가 쓴 글과 관리자가
 * 쓴 글을 구분해 놓은 것이 소용없어진다.
 */
public interface AdminInquiryRepository {

    /**
     * {@code status}가 비면 전부, 있으면 그 상태만. 값은 {@code RECEIVED} 또는 {@code ANSWERED}이고
     * 열거가 아니라 문자열인 이유는 그 열거가 다른 도메인 모듈에 살기 때문이다.
     *
     * <p>{@code limit}은 호출자가 이미 상한을 씌운 값이다. 여기서 다시 자르지 않는다.
     */
    CursorPage<AdminInquirySummary> findPage(String status, String cursor, int limit);

    Optional<AdminInquiryDetail> findDetail(UUID inquiryId);

    /**
     * <b>아직 답하지 않은 문의에만</b> 답을 적는다. 이미 답이 있으면 아무 행도 바뀌지 않고
     * {@code false}다.
     *
     * <p>조건을 쓰기 자체에 붙이는 이유는, 읽고 나서 쓰는 사이에 다른 관리자가 먼저 답할 수 있기
     * 때문이다. 그 창을 애플리케이션이 막을 방법이 없고, 놓치면 <b>먼저 나간 답이 조용히 덮인다</b> —
     * 사용자는 이미 그 답을 받았는데 콘솔에는 다른 답이 남는다.
     */
    default boolean answerIfUnanswered(UUID inquiryId, String answer, UUID answeredBy, Instant answeredAt) {
        return answerIfUnanswered(inquiryId, answer, answeredBy, answeredAt, InquiryAnswerOrigin.CONSOLE);
    }

    /**
     * @param answeredBy 답한 관리자. 자동 답({@link InquiryAnswerOrigin#AUTO})이면 비어 있다
     */
    boolean answerIfUnanswered(
            UUID inquiryId, String answer, UUID answeredBy, Instant answeredAt, InquiryAnswerOrigin origin);
}
