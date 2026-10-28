package com.jaeychoi.omnime.domain.support.triage;

import java.time.Duration;
import java.util.Objects;

/**
 * 분류의 정해진 규칙. 설정에서 온다 — 지시문에 두지 않는다(새어도 우회할 단서가 없게).
 *
 * @param autoReplyEnabled 끄면 자동 답 없이 모든 건이 사람에게 간다
 * @param minConfidence 자동 답에 필요한 확신(0~100)
 * @param autoRepliesPerUserPerDay 한 사람에게 하루에 보낼 수 있는 자동 답 수
 * @param staleAfter 분류 중으로 이만큼 지나면 죽은 것으로 보고 다시 집는다
 */
public record TriageSettings(
        boolean autoReplyEnabled, int minConfidence, int autoRepliesPerUserPerDay, Duration staleAfter) {
    public TriageSettings {
        Objects.requireNonNull(staleAfter, "staleAfter");
        if (minConfidence < 0 || minConfidence > 100 || autoRepliesPerUserPerDay < 0) {
            throw new IllegalArgumentException("invalid triage settings");
        }
    }
}
