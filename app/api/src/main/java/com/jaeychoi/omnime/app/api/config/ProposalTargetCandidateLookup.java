package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 사용자가 고를 후보 일정을 모은다. {@code domain:interpretation}과 {@code domain:schedule}을 엮는
 * 자리라 {@code app:api}에 둔다 — 제안은 일정 id만 들고 있고 화면은 제목과 시각이 필요하다.
 *
 * <p>목록 전체분을 <b>한 번에</b> 읽는다. 후보마다 한 건씩 읽으면 인박스 한 번이 N+1이 된다.
 *
 * <p>지워진 일정은 결과에서 빠질 뿐 오류가 아니다. 링크에 {@code ON DELETE CASCADE}가 걸려 있어 보통은
 * 링크부터 사라지지만, 사이에 지워진 경우까지 목록을 실패시킬 이유는 없다.
 */
@RequiredArgsConstructor
public class ProposalTargetCandidateLookup {

    private final ScheduleRepository schedules;

    /** 키는 제안 id, 값은 <b>제안이 정한 순서</b>의 후보 일정이다. 후보가 없는 제안은 키가 없다. */
    public Map<UUID, List<Schedule>> candidatesByProposal(UUID userId, Collection<ScheduleProposal> proposals) {
        Collection<UUID> scheduleIds = proposals.stream()
                .flatMap(proposal -> proposal.targetCandidateIds().stream())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Schedule> byId = schedules.findAllByIdInAndUserId(scheduleIds, userId).stream()
                .collect(Collectors.toMap(Schedule::id, Function.identity()));
        return proposals.stream()
                .filter(proposal -> !proposal.targetCandidateIds().isEmpty())
                .collect(Collectors.toMap(ScheduleProposal::id, proposal -> proposal.targetCandidateIds().stream()
                        .map(byId::get)
                        .filter(java.util.Objects::nonNull)
                        .toList()));
    }
}
