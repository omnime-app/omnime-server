package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.earlier.CreatedScheduleLookup;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 수락한 새 일정 제안이 만든 일정. 링크는 일정 쪽({@code schedules.interpretation_id})에만 있어 일정 저장소에서 읽는다 — 기록이 수락한
 * 제안에서 일정으로 건너갈 때({@code RequestProposalResponses})와 같은 조회다. 대화의 앞 턴(EARLIER)이 "추가했어요" 줄을 그리고, 그
 * 번호로 가리킨 말을 풀 때 쓴다.
 */
@RequiredArgsConstructor
final class ProposalCreatedSchedules implements CreatedScheduleLookup {

    private final ScheduleRepository schedules;

    @Override
    public Map<UUID, UUID> createdFrom(UUID userId, Collection<UUID> proposalIds) {
        if (proposalIds.isEmpty()) {
            return Map.of();
        }
        return schedules.findIdsByInterpretationIds(userId, proposalIds);
    }
}
