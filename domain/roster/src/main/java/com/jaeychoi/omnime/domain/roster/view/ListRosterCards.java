package com.jaeychoi.omnime.domain.roster.view;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RosterRequests;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRun;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.solve.RunStatus;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;
import com.jaeychoi.omnime.domain.roster.solve.SolveOutcome;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;

import lombok.RequiredArgsConstructor;

/**
 * 모임 상세의 근무표 카드(화면 6-1·6-2). <b>누가 무엇을 보는지는 서버가 정한다</b> — 앱이 거르는 것을 믿지 않는다.
 *
 * <ul>
 *   <li>모임장 — 지우지 않은 근무표 전부. 만드는 중·다듬기면 경고 수, 신청 받기면 멤버 수·보낸 사람 수·마감, 게시됐으면 오늘 근무. 모임장도
 *       근무하면 내 다음 근무가 붙는다. 대안 고르기는 마지막 대안 다섯(FULL) 계산이 카드를 정한다 — 도는 중이면 계산 중(SOLVING), 찾았으면
 *       대안 고르기와 대안 수, 못 찾았으면 계산 실패(SOLVE_FAILED)와 결과. 다듬기 중·게시 뒤의 다시 짜기도 도는 동안은 계산 중이다(게시된
 *       근무표는 오늘 근무를 그대로 싣는다). 빈 칸만 채우기·WHAT_IF는 카드를 바꾸지 않는다. 게시된 카드에는 승인을 기다리는 근무
 *       바꾸기 수가 붙는다.
 *   <li>근무할 멤버 — 줄이 있는(떠나지 않은) 근무표만. 직접 배정은 게시 전에 보이지 않는다. 신청 받기는 마감 전이면 마감과 내가 보낸 때만,
 *       마감 뒤 게시 전이면 이름과 "만들고 있어요"(PREPARING)만, 게시됐으면 내 다음 근무·오늘 근무·내 근무 수·내가 답할 근무 바꾸기 수.
 *   <li>근무하지 않는 멤버 — 아무것도 없다.
 * </ul>
 *
 * 기간이 끝난 게시된 근무표는 목록에 넣지 않고 수만 센다. "오늘"은 근무표의 시간대로 센 날이다.
 */
@RequiredArgsConstructor
public class ListRosterCards {

    private final Rosters rosters;
    private final RosterTeams teams;
    private final CheckRoster check;
    private final RosterRequests requests;
    private final RosterSolveRuns runs;
    private final RosterSwaps swaps;
    private final Clock clock;
    private final ViewRosterSwaps swapViews;

    public RosterCards of(UUID userId, UUID teamId) {
        RosterTeam team = teams.requireMember(userId, teamId);
        boolean owner = team.isOwner(userId);
        Instant now = clock.instant();
        // 근무할 멤버인지는 한 번에 묻는다 — 끝난 근무표는 스냅샷을 읽지 않고 센다.
        Set<UUID> mine = rosters.rostersWithMember(teamId, userId);
        List<RosterSummary> summaries = rosters.listByTeam(teamId);
        Map<UUID, Integer> approvals = owner
                ? swaps.pendingApprovals(summaries.stream()
                        .map(RosterSummary::roster)
                        .filter(Roster::isPublished)
                        .map(Roster::id)
                        .toList())
                : Map.of();
        List<RosterCard> cards = new ArrayList<>();
        int past = 0;
        for (RosterSummary summary : summaries) {
            Roster roster = summary.roster();
            boolean member = mine.contains(roster.id());
            if (!owner && !member) {
                continue;
            }
            if (roster.isPublished()) {
                if (roster.endDate().isBefore(LocalDate.ofInstant(now, roster.timezone()))) {
                    past++;
                    continue;
                }
                RosterCardState state =
                        owner && fullRunActive(roster) ? RosterCardState.SOLVING : RosterCardState.PUBLISHED;
                Integer pending = owner ? approvals.getOrDefault(roster.id(), 0) : null;
                Integer toAnswer = member ? swapViews.toAnswerCount(userId, roster.id()) : null;
                rosters.publishedSnapshot(roster.id())
                        .map(PublishedShifts::of)
                        .ifPresent(shifts ->
                                cards.add(publishedCard(shifts, state, userId, member, pending, toAnswer, now)));
            } else if (owner) {
                cards.add(ownerDraftCard(roster, summary.memberCount(), member ? userId : null));
            } else {
                memberDraftCard(roster, userId, now).ifPresent(cards::add);
            }
        }
        cards.sort(Comparator.comparing((RosterCard card) -> card.state() == RosterCardState.PUBLISHED)
                .thenComparing(card -> card.roster().startDate())
                .thenComparing(card -> card.roster().id()));
        return new RosterCards(cards, past, owner);
    }

    /**
     * @param state 게시됨, 모임장에게는 게시 뒤 다시 짜기(대안 다섯)가 도는 동안 계산 중 — 게시된 표의 칸은 그대로 싣는다
     * @param pendingSwapApprovals 모임장에게만 — 승인을 기다리는 근무 바꾸기 수
     * @param swapsToAnswer 근무할 멤버에게만 — 내가 답할 근무 바꾸기 수
     */
    private static RosterCard publishedCard(
            PublishedShifts shifts,
            RosterCardState state,
            UUID userId,
            boolean member,
            Integer pendingSwapApprovals,
            Integer swapsToAnswer,
            Instant now) {
        UUID me = member ? shifts.memberOf(userId).orElse(null) : null;
        return new RosterCard(
                shifts.roster(),
                state,
                null,
                null,
                null,
                shifts.on(shifts.today(now)),
                me == null ? null : shifts.nextOf(me, now).orElse(null),
                me == null ? null : shifts.workDaysOf(me),
                me == null ? null : shifts.weekendDaysOf(me),
                null,
                null,
                null,
                null,
                pendingSwapApprovals,
                swapsToAnswer);
    }

    /** @param me 모임장도 근무할 멤버면 모임장, 아니면 비어 있다 — 내가 보낸 때를 싣는다 */
    private RosterCard ownerDraftCard(Roster roster, int memberCount, UUID me) {
        RosterStatus status = roster.status();
        RosterCardState state =
                switch (status) {
                    case DRAFT -> RosterCardState.DRAFT;
                    case REQUESTING -> RosterCardState.REQUESTING;
                    case CHOOSING -> RosterCardState.CHOOSING;
                    case EDITING, PUBLISHED -> RosterCardState.EDITING;
                };
        Integer candidates = null;
        SolveOutcome outcome = null;
        if (status == RosterStatus.CHOOSING || status == RosterStatus.EDITING) {
            // 카드는 대안 다섯(FULL) 계산만 본다 — 빈 칸만 채우기·WHAT_IF는 카드를 바꾸지 않는다.
            Optional<RosterSolveRun> latest = runs.latest(roster.id(), Set.of(SolveKind.FULL));
            if (latest.isPresent() && latest.get().status().active()) {
                state = RosterCardState.SOLVING;
            } else if (latest.isPresent() && status == RosterStatus.CHOOSING) {
                RosterSolveRun run = latest.get();
                if (run.status() == RunStatus.DONE && run.outcome() == SolveOutcome.FOUND) {
                    candidates = runs.candidates(run.id()).size();
                } else {
                    state = RosterCardState.SOLVE_FAILED;
                    outcome = run.outcome();
                }
            }
        }
        Integer warnings = state == RosterCardState.DRAFT || state == RosterCardState.EDITING
                ? rosters.snapshot(roster.id())
                        .map(check::warningsOf)
                        .map(found -> found.openWarnings())
                        .orElse(0)
                : null;
        boolean requesting = state == RosterCardState.REQUESTING;
        Integer submitted = null;
        Integer members = memberCount;
        Instant mine = null;
        if (requesting) {
            Optional<RosterSnapshot> snapshot = rosters.snapshot(roster.id());
            SubmittedRequests received = snapshot.map(check::requestsOf).orElse(SubmittedRequests.NONE);
            // 신청 수는 회원 멤버만 센다 — 임시 멤버는 모임장이 대신 입력해 "N명 중 M명" 어디에도 들지 않는다(신청 현황과 같다).
            Set<UUID> guests = snapshot.map(found -> found.guests().stream()
                            .map(com.jaeychoi.omnime.domain.roster.RosterMember::memberId)
                            .collect(java.util.stream.Collectors.toSet()))
                    .orElse(Set.of());
            submitted = (int) received.byMember().entrySet().stream()
                    .filter(entry -> !guests.contains(entry.getKey()))
                    .filter(entry -> entry.getValue().submitted())
                    .count();
            members = snapshot.map(found -> (int) found.members().stream()
                            .filter(member -> !member.left() && !member.guest())
                            .count())
                    .orElse(memberCount);
            mine = me == null
                    ? null
                    : snapshot.flatMap(found -> found.memberOf(me))
                            .flatMap(member -> received.of(member.memberId()))
                            .map(MemberRequest::submittedAt)
                            .orElse(null);
        }
        return new RosterCard(
                roster,
                state,
                warnings,
                requesting ? members : null,
                requesting ? roster.requestDeadline() : null,
                null,
                null,
                null,
                null,
                submitted,
                mine,
                candidates,
                outcome);
    }

    /** 마지막 대안 다섯(FULL) 계산이 대기·실행 중인가. */
    private boolean fullRunActive(Roster roster) {
        return runs.latest(roster.id(), Set.of(SolveKind.FULL))
                .map(run -> run.status().active())
                .orElse(false);
    }

    /**
     * 게시 전 근무표를 근무할 멤버가 보는 카드(화면 6-2). <b>직접 배정은 게시 전에 아무것도 보이지 않는다</b> — 모임장이 짜는 중인 표다. 신청
     * 받기는 마감 전이면 신청 받는 중(마감 시각)이고, 마감이 지났으면 "근무표를 만들고 있어요"(PREPARING)만이다.
     */
    private Optional<RosterCard> memberDraftCard(Roster roster, UUID userId, Instant now) {
        if (roster.mode() != RosterMode.REQUESTS) {
            return Optional.empty();
        }
        boolean open = roster.status() == RosterStatus.REQUESTING
                && roster.requestDeadline() != null
                && now.isBefore(roster.requestDeadline());
        if (roster.status() == RosterStatus.DRAFT) {
            return Optional.empty();
        }
        return Optional.of(new RosterCard(
                roster,
                open ? RosterCardState.REQUESTING : RosterCardState.PREPARING,
                null,
                null,
                open ? roster.requestDeadline() : null,
                null,
                null,
                null,
                null,
                null,
                open
                        ? rosters.snapshot(roster.id())
                                .flatMap(snapshot -> snapshot.memberOf(userId))
                                .flatMap(member -> requests.find(roster.id(), member.memberId()))
                                .map(MemberRequest::submittedAt)
                                .orElse(null)
                        : null));
    }
}
