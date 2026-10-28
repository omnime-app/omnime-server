package com.jaeychoi.omnime.domain.support.decide;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.support.CaseDecision;

/**
 * 운영 채널에서 온 버튼 하나를 해석한 것. 서명 확인은 어댑터가 이미 했다.
 *
 * @param version 버튼에 실려 있던 건 버전
 * @param channelUserRef 누른 사람(운영 채널의 사용자 id)
 * @param text 창에 쓴 글([답변]·[중간 안내]). 버튼만 누른 것이면 비어 있다
 * @param sendDespiteWarning 나가는 문 검사 경고를 보고도 "그대로 보내기"를 눌렀다
 */
public record OpsInteraction(
        UUID caseId,
        CaseDecision decision,
        int version,
        String channelUserRef,
        Optional<String> text,
        boolean sendDespiteWarning) {
    public OpsInteraction {
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(channelUserRef, "channelUserRef");
        text = text == null ? Optional.empty() : text.map(String::strip).filter(value -> !value.isEmpty());
    }
}
