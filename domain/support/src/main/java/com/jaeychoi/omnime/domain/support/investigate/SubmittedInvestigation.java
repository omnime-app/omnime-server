package com.jaeychoi.omnime.domain.support.investigate;

import java.util.List;

/**
 * 조사 에이전트가 낸 그대로. 아직 아무것도 믿지 않는다 — {@link EvidenceCheck}가 근거 번호를 장부와 맞춘 뒤에야 {@link Investigation}이
 * 된다.
 *
 * @param findings 한 줄마다 {@code "[e1,e3] 문장"} 모양
 * @param gaps 확인하지 못한 것
 * @param guidanceEvidence 안내 코드값을 받치는 근거 번호
 * @param evidence 이번 실행에서 도구가 모은 근거(장부)
 */
public record SubmittedInvestigation(
        List<String> findings,
        List<String> gaps,
        UserGuidance guidance,
        List<String> guidanceEvidence,
        List<Evidence> evidence) {
    public SubmittedInvestigation {
        findings = List.copyOf(findings);
        gaps = List.copyOf(gaps);
        guidance = guidance == null ? UserGuidance.NONE : guidance;
        guidanceEvidence = List.copyOf(guidanceEvidence);
        evidence = List.copyOf(evidence);
    }
}
