package com.jaeychoi.omnime.domain.admin.inquiry;

import java.time.Instant;
import java.util.UUID;

/**
 * 문의 목록의 한 줄.
 *
 * <p><b>본문이 없다.</b> 목록은 "무엇이 밀려 있나"까지만 답한다 — 목록을 여는 것만으로 전 문의의
 * 내용이 브라우저에 내려오면, 누가 무엇을 열어 봤는지 적어 둔 감사 로그가 아무것도 증명하지 못한다.
 * 내용을 보려면 한 건을 열어야 하고, 그 순간이 기록된다({@link GetAdminInquiry}).
 *
 * <p>연락처도 없다. 목록에서 답할 일이 없으므로 필요하지 않고, 필요하지 않은 개인정보는 내려보내지
 * 않는 것이 가리는 것보다 낫다.
 *
 * <p>{@code category}와 {@code status}가 열거가 아니라 문자열인 이유는 그 열거가
 * {@code domain:inquiry}에 살기 때문이다. 도메인 모듈끼리 의존하지 않으므로 여기서는 값만 실어
 * 나르고, 이름을 붙여 읽는 일은 콘솔이 한다.
 */
public record AdminInquirySummary(
        UUID id,
        String category,
        String title,
        String status,
        Instant createdAt,
        Instant answeredAt,
        String userNickname) {}
