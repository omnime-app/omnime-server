package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;

/**
 * 정해진 대상들에 이 변경을 얹으면 <b>애매한지</b>({@link ChangeUnclearReason}). 대상의 모양(종일·여러 날·반복·기념일·회차)은
 * {@code domain:schedule}에 있어 {@code app:api}가 채운다 — 반영과 같은 계산으로 본다.
 */
public interface TargetChangeCheck {

    /** 아무것도 보지 않는다(시험 등 이 포트를 모르는 조립). */
    TargetChangeCheck NONE = (userId, change, targetIds, snapshots, said) -> Optional.empty();

    /**
     * @param snapshots 찾을 때의 시각 — 반복 대상이면 가리킨 회차가 들어 있다
     * @param said 모델이 읽은 회차 범위. 말하지 않았으면 비어 있다
     * @return 걸린 까닭 중 우선순위가 가장 높은 것 하나. 없으면 빈 값
     */
    Optional<ChangeUnclearReason> unclearOf(
            UUID userId,
            ScheduleDraft change,
            List<UUID> targetIds,
            Map<UUID, TargetSnapshot> snapshots,
            OccurrenceScope said);
}
