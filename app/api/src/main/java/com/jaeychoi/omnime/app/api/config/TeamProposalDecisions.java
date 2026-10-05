package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ProposalAlreadyHandledException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/**
 * 모임의 "AI가 찾은 일정"(2026-10-05 연동 모임 서버 설계 9절). 제안은 {@code domain:interpretation}, 모임 일정은
 * {@code domain:schedule}의 것이라 엮는 일은 {@code app:api}가 한다.
 *
 * <p><b>한 번만 처리한다.</b> 멤버인지·진행 중인 모임인지 먼저 보고(모르는 사람에게 처리 여부를 알려 주지 않는다), 제안 줄을 잠근
 * 뒤({@code FOR UPDATE}) 아직 기다리는 중이면 처리한다. 두 멤버가 동시에 누르면 뒤의 사람이 잠금에서 기다렸다가 409를 받는다. 모임
 * 일정 만들기가 실패하면(끝나는 날 뒤 등) 트랜잭션이 통째로 되돌아가 제안은 그대로 남는다.
 *
 * <p>누가 처리하면 목록이 기다리는 제안만 주므로 모두에게서 사라진다. 다른 멤버 화면은 다음에 불러올 때 빠진다.
 *
 * <p>잠금 순서는 제안 줄 → 새 일정 줄이다. 모임 일정 만들기는 새 줄만 쓰므로 다른 잠금과 겹치지 않는다.
 */
@RequiredArgsConstructor
public final class TeamProposalDecisions {

    private final ScheduleProposalRepository proposals;
    private final CreateTeamSchedule createTeamSchedule;
    private final TeamDirectory teams;
    private final ProposalOriginLookup origins;
    private final TransactionTemplate transactionTemplate;
    private final Teams teamStore;

    /** 내가 멤버인 진행 중인 모임의 꼬리표(id·이름·색). AI 탭 제안 목록이 모임 제안을 함께 싣는 데 쓴다. */
    public Map<UUID, TeamCard> activeTeamsOf(UUID userId) {
        Map<UUID, TeamCard> cards = new LinkedHashMap<>();
        teamStore.teamsOf(userId).stream()
                .filter(state -> state.team().isActive())
                .forEach(state -> cards.put(
                        state.team().id(),
                        new TeamCard(
                                state.team().id(),
                                state.team().name(),
                                state.team().color())));
        return cards;
    }

    /** 이 모임들의 기다리는 제안, 새것부터. 부르는 쪽이 멤버인 진행 중 모임만 넘긴다. */
    public List<ScheduleProposal> pendingOf(Collection<UUID> teamIds) {
        return proposals.findPendingByTeamIds(teamIds);
    }

    /**
     * 이 모임의 기다리는 제안, 새것부터. 멤버 누구나 본다. 끝난 모임과 삭제 대기 모임은 빈 목록이다 — 모임 일정을 만들 수 없다.
     *
     * @throws TeamUnavailableException 보이지 않는 모임이다(404)
     */
    public List<ScheduleProposal> pending(UUID userId, UUID teamId) {
        return visibleStatus(userId, teamId) == TeamLifecycle.ACTIVE
                ? proposals.findPendingByTeamIds(List.of(teamId))
                : List.of();
    }

    /** 이 사람에게 보이는 모임의 상태. 삭제 대기 모임은 모임장에게만 보인다 — 모임 일정 목록과 같은 규칙이다. */
    private TeamLifecycle visibleStatus(UUID userId, UUID teamId) {
        TeamMemberRole role = teams.roleOf(teamId, userId)
                .orElseThrow(() -> new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND));
        TeamLifecycle status = teams.statusOf(teamId)
                .orElseThrow(() -> new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND));
        if (status == TeamLifecycle.PENDING_DELETE && role != TeamMemberRole.OWNER) {
            throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND);
        }
        return status;
    }

    /**
     * "모임 일정으로" — 멤버가 고친 폼으로 모임 일정을 만들고 제안을 수락으로 적는다. 만든 사람은 누른 멤버다.
     *
     * @throws TeamUnavailableException 멤버가 아니다(404) · 진행 중인 모임이 아니다(410)
     * @throws ScheduleProposalNotFoundException 이 모임의 제안이 아니다(404)
     * @throws ProposalAlreadyHandledException 다른 멤버가 먼저 처리했다(409)
     */
    public Schedule accept(UUID userId, UUID teamId, UUID proposalId, NewTeamSchedule input) {
        requireActiveMember(userId, teamId);
        return transactionTemplate.execute(status -> {
            ScheduleProposal proposal = lockPending(teamId, proposalId);
            Schedule schedule =
                    createTeamSchedule.createFromProposal(userId, teamId, input, proposal.id(), origins.of(proposal));
            resolve(teamId, proposal, ProposalStatus.ACCEPTED, userId);
            return schedule;
        });
    }

    /**
     * "무시" — 제안을 거절로 적는다. 묻지 않고 바로 한다.
     *
     * @throws ProposalAlreadyHandledException 다른 멤버가 먼저 처리했다(409)
     */
    public void dismiss(UUID userId, UUID teamId, UUID proposalId) {
        requireActiveMember(userId, teamId);
        transactionTemplate.executeWithoutResult(status -> {
            ScheduleProposal proposal = lockPending(teamId, proposalId);
            resolve(teamId, proposal, ProposalStatus.REJECTED, userId);
        });
    }

    private void requireActiveMember(UUID userId, UUID teamId) {
        if (visibleStatus(userId, teamId) != TeamLifecycle.ACTIVE) {
            throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.ENDED);
        }
    }

    private ScheduleProposal lockPending(UUID teamId, UUID proposalId) {
        ScheduleProposal proposal = proposals
                .lockTeamProposal(proposalId, teamId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));
        if (proposal.status() != ProposalStatus.PENDING) {
            throw new ProposalAlreadyHandledException(proposalId);
        }
        return proposal;
    }

    private void resolve(UUID teamId, ScheduleProposal proposal, ProposalStatus next, UUID userId) {
        if (!proposals.resolveTeamProposal(proposal.id(), teamId, next, userId)) {
            throw new ProposalAlreadyHandledException(proposal.id());
        }
    }
}
