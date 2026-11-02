package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionStore;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;
import com.jaeychoi.omnime.domain.assistant.ref.EntityVisibility;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.memo.GetMemo;
import com.jaeychoi.omnime.domain.memo.MemoNotFoundException;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 종류마다 "이 사람이 앱에서 볼 수 있나". 앱 화면이 쓰는 검사를 그대로 부른다 — 에이전트가 앱보다 더 보지 못하게.
 *
 * <ul>
 *   <li>일정: 앱의 일정 상세와 같은 {@link ViewSchedule#view}(주인·멤버·모임 보기·차단·삭제 대기). 지금 해석 길에 없던 차단
 *       거르기(G2)가 여기서 걸린다. 지운 일정은 여기서 보이지 않는다
 *   <li>지운 일정: 내가 되살릴 수 있게 지운 내 일정({@link DeletedSchedules#find})
 *   <li>모임: 멤버이고, 삭제 대기가 아니거나 내가 모임장
 *   <li>초대: 그 모임 일정이 지금 보이는 것
 *   <li>제안: 내 제안
 *   <li>확인 카드: 내 카드
 *   <li>일정 조율: 물어본 사람(앱의 조율 화면과 같은 검사)
 *   <li>보관함: 내 요청
 *   <li>메모: 내 메모(앱의 메모 보기와 같은 {@link GetMemo})
 *   <li>근무표: 그 모임의 모임장이거나 그 근무표의 근무할 멤버(앱의 근무표 카드와 같다)
 *   <li>근무 바꾸기: 앱의 요청 화면과 같은 {@link ViewRosterSwaps#get}(요청한 사람·상대·모임장·물은 사람)
 *   <li>근무 종류: 내 종류이고 성격이 지금 근무({@link ShiftTypes#shiftCategory})
 * </ul>
 */
public final class AssistantVisibility {

    private AssistantVisibility() {}

    public static EntityVisibility of(
            ViewSchedule viewSchedule,
            TeamDirectory teams,
            ScheduleProposalRepository proposals,
            PendingActionStore actions,
            GetMemo memos,
            InterpretationJobRepository jobs,
            PollDesk polls,
            DeletedSchedules deletedSchedules,
            Rosters rosters,
            RosterTeams rosterTeams,
            ViewRosterSwaps rosterSwaps) {
        return of(
                viewSchedule,
                teams,
                proposals,
                actions,
                memos,
                jobs,
                polls,
                deletedSchedules,
                rosters,
                rosterTeams,
                rosterSwaps,
                ShiftTypes.NONE);
    }

    public static EntityVisibility of(
            ViewSchedule viewSchedule,
            TeamDirectory teams,
            ScheduleProposalRepository proposals,
            PendingActionStore actions,
            GetMemo memos,
            InterpretationJobRepository jobs,
            PollDesk polls,
            DeletedSchedules deletedSchedules,
            Rosters rosters,
            RosterTeams rosterTeams,
            ViewRosterSwaps rosterSwaps,
            ShiftTypes shiftTypes) {
        EntityVisibility schedule = (principal, kind, id) -> scheduleVisible(viewSchedule, principal, id);
        return EntityVisibility.byKind(Map.<EntityKind, EntityVisibility>ofEntries(
                Map.entry(AssistantKinds.SCHEDULE, schedule),
                Map.entry(AssistantKinds.DELETED_SCHEDULE, (principal, kind, id) -> deletedSchedules
                        .find(principal.userId(), id)
                        .isPresent()),
                Map.entry(AssistantKinds.INVITE, schedule),
                Map.entry(AssistantKinds.TEAM, (principal, kind, id) -> teamVisible(teams, principal, id)),
                Map.entry(AssistantKinds.PROPOSAL, (principal, kind, id) -> proposals
                        .findByIdAndUserId(id, principal.userId())
                        .isPresent()),
                Map.entry(AssistantKinds.ACTION, (principal, kind, id) -> actions.find(principal.userId(), id)
                        .isPresent()),
                Map.entry(AssistantKinds.MEMO, (principal, kind, id) -> memoVisible(memos, principal, id)),
                Map.entry(AssistantKinds.HELD, (principal, kind, id) -> jobs.findByIdAndUserId(id, principal.userId())
                        .isPresent()),
                Map.entry(AssistantKinds.PHOTOS, (principal, kind, id) -> jobs.findByIdAndUserId(id, principal.userId())
                        .filter(job -> !job.objectKeys().isEmpty() && job.roomOrigin() == null)
                        .isPresent()),
                Map.entry(AssistantKinds.POLL, (principal, kind, id) -> polls.visibleTo(principal.userId(), id)),
                Map.entry(
                        AssistantKinds.ROSTER,
                        (principal, kind, id) -> rosterVisible(rosters, rosterTeams, principal, id)),
                Map.entry(AssistantKinds.ROSTER_SWAP, (principal, kind, id) -> swapVisible(rosterSwaps, principal, id)),
                Map.entry(AssistantKinds.SHIFT_CATEGORY, (principal, kind, id) -> shiftTypes
                        .shiftCategory(principal.userId(), id)
                        .isPresent())));
    }

    private static boolean scheduleVisible(ViewSchedule viewSchedule, AgentPrincipal principal, UUID scheduleId) {
        try {
            viewSchedule.view(principal.userId(), scheduleId);
            return true;
        } catch (ScheduleNotFoundException hidden) {
            return false;
        }
    }

    private static boolean rosterVisible(Rosters rosters, RosterTeams teams, AgentPrincipal principal, UUID rosterId) {
        Optional<Roster> roster = rosters.find(rosterId);
        if (roster.isEmpty()) {
            return false;
        }
        UUID me = principal.userId();
        try {
            RosterTeam team = teams.requireMember(me, roster.get().teamId());
            return team.isOwner(me)
                    || rosters.rostersWithMember(roster.get().teamId(), me).contains(rosterId);
        } catch (DomainException hidden) {
            return false;
        }
    }

    private static boolean swapVisible(ViewRosterSwaps swaps, AgentPrincipal principal, UUID swapId) {
        try {
            swaps.get(principal.userId(), swapId);
            return true;
        } catch (DomainException hidden) {
            return false;
        }
    }

    private static boolean memoVisible(GetMemo memos, AgentPrincipal principal, UUID memoId) {
        try {
            memos.get(principal.userId(), memoId);
            return true;
        } catch (MemoNotFoundException hidden) {
            return false;
        }
    }

    private static boolean teamVisible(TeamDirectory teams, AgentPrincipal principal, UUID teamId) {
        var role = teams.roleOf(teamId, principal.userId());
        if (role.isEmpty()) {
            return false;
        }
        Optional<TeamLifecycle> status = teams.statusOf(teamId);
        return status.isPresent()
                && (status.get() != TeamLifecycle.PENDING_DELETE || role.get() == TeamMemberRole.OWNER);
    }
}
