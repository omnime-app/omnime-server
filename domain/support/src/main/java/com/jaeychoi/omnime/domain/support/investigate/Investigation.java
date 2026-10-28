package com.jaeychoi.omnime.domain.support.investigate;

import java.util.List;

/**
 * 근거를 맞춰 본 조사 결과. <b>추론하지 않는다</b>(2026-10-28 사용자 지시) — 확인된 것은 모두 장부에 있는 근거를 달고 있고, "원인 추정" 칸은
 * 없다. 확인된 것이 없으면 결론 없이({@link Outcome#INCONCLUSIVE}) 모은 근거와 확인하지 못한 것을 운영자에게 넘긴다.
 *
 * @param droppedUnsupported 근거가 없거나 장부에 없는 번호를 달아 뺀 줄 수
 */
public record Investigation(
        Outcome outcome,
        List<Finding> findings,
        List<String> gaps,
        List<Evidence> evidence,
        int droppedUnsupported,
        UserGuidance guidance) {

    public enum Outcome {
        CONFIRMED,
        INCONCLUSIVE
    }

    public record Finding(List<String> evidenceIds, String statement) {
        public Finding {
            evidenceIds = List.copyOf(evidenceIds);
        }
    }

    public Investigation {
        findings = List.copyOf(findings);
        gaps = List.copyOf(gaps);
        evidence = List.copyOf(evidence);
    }
}
