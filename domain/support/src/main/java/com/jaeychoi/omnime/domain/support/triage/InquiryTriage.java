package com.jaeychoi.omnime.domain.support.triage;

import java.util.Objects;

import com.jaeychoi.omnime.domain.support.CaseTopic;

/**
 * 문의 분류 에이전트가 낸 것. 사용자에게 갈 글은 조각(공감·답·마무리 가운데 말)으로만 받는다 — 인사와 마무리는 코드가 씌우고, 나가는 문
 * 검사를 지나야 쓰인다.
 *
 * @param confidence 0~100
 * @param opsReason 운영자만 보는 까닭. 사용자 쪽으로 가는 길이 없다
 */
public record InquiryTriage(
        CaseTopic topic, int confidence, String opsReason, String empathy, String answer, String closing) {
    public InquiryTriage {
        Objects.requireNonNull(topic, "topic");
        confidence = Math.max(0, Math.min(100, confidence));
        opsReason = opsReason == null ? "" : opsReason.strip();
    }
}
