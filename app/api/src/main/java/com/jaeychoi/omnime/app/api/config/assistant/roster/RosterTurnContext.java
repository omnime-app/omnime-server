package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 이 사람이 지금 근무표 일을 하고 있는가 — 앞문과 안내가 맥락 없는 짧은 말("신청 마감해 줘", "다 승인해 줘", "14일도 안 돼", "나한테 온 거 있어?")을
 * 근무 쪽으로 읽을 근거(실측 10-31: 이런 말 11건이 모임·일정·잡담으로 갔다). 코드가 센다 — 모델이 짐작하지 않는다.
 *
 * <ul>
 *   <li>근무표 일이 있다 — 모임장이고 그 모임에 끝나지 않은 근무표(만드는 중·신청 받는 중·고르기·다듬기·게시됨)가 있거나, 끝나지 않은 근무표의 근무할
 *       멤버다(게시 전이면 신청 받는 중·만들고 있어요). 기간이 끝난 게시 근무표는 세지 않는다.
 *   <li>열린 일의 수 — 신청 받는 근무표, 승인할 근무 바꾸기(모임장), 답할 근무 바꾸기·모임장의 물어보기(멤버).
 * </ul>
 *
 * <p>모델에게는 수만 간다 — 이름·제목·남의 글은 싣지 않는다(#508: 지시문 자리의 글은 지시로 읽힐 수 있다).
 */
@RequiredArgsConstructor
public final class RosterTurnContext {
    private final RosterDesk.MyTeams myTeams;
    private final Rosters rosters;
    private final RosterTeams teams;
    private final RosterSwaps swaps;
    private final ViewRosterSwaps swapViews;
    private final AskRosterMember asks;
    private final Clock clock;

    /**
     * 근무표 일의 수.
     *
     * @param leads 끝나지 않은 근무표가 있는 모임의 모임장이다
     * @param works 끝나지 않은 근무표의 근무할 멤버다
     */
    public record Line(
            boolean leads, boolean works, int requestsOpen, int swapsToApprove, int swapsToAnswer, int asksToAnswer) {

        /** 안내 지시문 끝에 붙는 한 줄 — 수와 참거짓만. */
        public String text() {
            return "CONTEXT: has_active_roster=true; leads_roster=" + leads + "; works_roster="
                    + works + "; requests_open=" + requestsOpen + "; swaps_to_approve=" + swapsToApprove
                    + "; swaps_to_answer=" + swapsToAnswer + "; asks_to_answer=" + asksToAnswer;
        }
    }

    /** 근무표 일이 없으면 비어 있다. */
    public Optional<Line> of(UUID userId) {
        boolean leads = false;
        boolean works = false;
        int requestsOpen = 0;
        int toApprove = 0;
        int toAnswer = 0;
        int asked = 0;
        for (RosterDesk.TeamLabel team : myTeams.of(userId)) {
            try {
                boolean owner = teams.ownerOf(team.id()).map(userId::equals).orElse(false);
                Set<UUID> mine = rosters.rostersWithMember(team.id(), userId);
                List<Roster> live = rosters.listByTeam(team.id()).stream()
                        .map(RosterSummary::roster)
                        .filter(roster -> !ended(roster))
                        .filter(roster ->
                                owner || (mine.contains(roster.id()) && roster.status() != RosterStatus.DRAFT))
                        .toList();
                if (live.isEmpty()) {
                    continue;
                }
                leads |= owner;
                works |= live.stream().anyMatch(roster -> mine.contains(roster.id()));
                requestsOpen += (int) live.stream()
                        .filter(roster -> roster.status() == RosterStatus.REQUESTING)
                        .count();
                List<UUID> published = live.stream()
                        .filter(Roster::isPublished)
                        .map(Roster::id)
                        .toList();
                if (owner && !published.isEmpty()) {
                    toApprove += swaps.pendingApprovals(published).values().stream()
                            .mapToInt(Integer::intValue)
                            .sum();
                }
                for (UUID rosterId : published) {
                    if (mine.contains(rosterId)) {
                        toAnswer += swapViews.toAnswerCount(userId, rosterId);
                    }
                }
                if (!mine.isEmpty()) {
                    asked += asks.pendingFor(userId, team.id()).size();
                }
            } catch (DomainException hidden) {
                // 보이지 않는 모임은 세지 않는다.
            }
        }
        if (!leads && !works) {
            return Optional.empty();
        }
        return Optional.of(new Line(leads, works, requestsOpen, toApprove, toAnswer, asked));
    }

    /** 기간이 끝난 게시 근무표 — 근무표의 시간대로 센 오늘이 끝 날 뒤다. */
    private boolean ended(Roster roster) {
        return roster.isPublished()
                && roster.timezone() != null
                && roster.endDate().isBefore(LocalDate.now(clock.withZone(roster.timezone())));
    }
}
