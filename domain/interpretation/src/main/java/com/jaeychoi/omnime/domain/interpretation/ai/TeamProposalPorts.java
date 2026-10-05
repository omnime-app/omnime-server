package com.jaeychoi.omnime.domain.interpretation.ai;

import com.jaeychoi.omnime.domain.interpretation.proposal.TeamProposalApplier;

/**
 * 모임 연동의 해석이 쓰는 바깥 일 둘 — 자동이면 모임 일정 만들기, 그리고 모임 일정과의 중복 보기. 해석 서비스의 인자를 둘씩 늘리지
 * 않으려고 묶는다.
 */
public record TeamProposalPorts(TeamProposalApplier applier, TeamDuplicateLookup duplicates) {

    /** 모임 일정을 모르는 조립(시험). 모임 제안은 언제나 확인으로 남고 중복은 없다. */
    public static final TeamProposalPorts NONE =
            new TeamProposalPorts(TeamProposalApplier.NONE, TeamDuplicateLookup.NONE);
}
