package com.jaeychoi.omnime.domain.admin.inquiry;

import java.time.Instant;
import java.util.UUID;

/**
 * 문의 한 건의 전부. 목록과 달리 본문과 연락처가 실린다 — 답을 쓰려면 읽어야 하기 때문이다.
 *
 * <p>{@code contactEmail}은 <b>서버가 가린 값</b>이다({@code ja****@gmail.com}). 원문을 내려보내고
 * 화면에서 가리는 방식을 쓰지 않는 이유는 {@code MaskedEmail}에 적어 두었다. 답장은 콘솔이 아니라
 * 메일함에서 보내므로 원문이 화면에 있을 이유가 없다.
 *
 * <p>{@code answeredByEmail}은 가리지 않는다. 관리자끼리 서로를 알아보라고 있는 값이고, 가리면
 * 같은 도메인을 쓰는 담당자들이 구분되지 않아 "누가 답했나"를 답하지 못한다.
 */
public record AdminInquiryDetail(
        UUID id,
        String category,
        String title,
        String content,
        String contactEmail,
        String status,
        Instant createdAt,
        String answer,
        Instant answeredAt,
        String answeredByEmail,
        UUID userId,
        String userNickname) {}
