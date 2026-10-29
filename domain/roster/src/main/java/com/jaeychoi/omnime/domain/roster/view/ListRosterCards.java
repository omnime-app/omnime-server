package com.jaeychoi.omnime.domain.roster.view;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;

import lombok.RequiredArgsConstructor;

/**
 * 모임 상세의 근무표 카드(화면 6-1·6-2). <b>누가 무엇을 보는지는 서버가 정한다</b> — 앱이 거르는 것을 믿지 않는다.
 *
 * <ul>
 *   <li>모임장 — 지우지 않은 근무표 전부. 만드는 중·다듬기면 경고 수, 신청 받기면 멤버 수·마감, 게시됐으면 오늘 근무. 모임장도 근무하면 내 다음
 *       근무가 붙는다.
 *   <li>근무할 멤버 — 줄이 있는 근무표만. 게시 전에는 이름과 "만들고 있어요"(PREPARING)만, 신청 받기면 마감만, 게시됐으면 내 다음 근무·오늘
 *       근무·내 근무 수.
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
    private final Clock clock;

    public RosterCards of(UUID userId, UUID teamId) {
        RosterTeam team = teams.requireMember(userId, teamId);
        boolean owner = team.isOwner(userId);
        Instant now = clock.instant();
        List<RosterCard> cards = new ArrayList<>();
        int past = 0;
        for (RosterSummary summary : rosters.listByTeam(teamId)) {
            Roster roster = summary.roster();
            RosterSnapshot published = rosters.publishedSnapshot(roster.id()).orElse(null);
            if (published == null) {
                continue;
            }
            boolean member =
                    published.members().stream().map(RosterMember::userId).anyMatch(userId::equals);
            if (!owner && !member) {
                continue;
            }
            if (roster.isPublished()) {
                PublishedShifts shifts = PublishedShifts.of(published);
                if (shifts.endedBefore(now)) {
                    past++;
                    continue;
                }
                cards.add(publishedCard(shifts, userId, member, now));
            } else {
                cards.add(owner ? ownerDraftCard(roster, summary.memberCount()) : memberDraftCard(roster));
            }
        }
        cards.sort(Comparator.comparing((RosterCard card) -> card.state() == RosterCardState.PUBLISHED)
                .thenComparing(card -> card.roster().startDate())
                .thenComparing(card -> card.roster().id()));
        return new RosterCards(cards, past, owner);
    }

    private static RosterCard publishedCard(PublishedShifts shifts, UUID userId, boolean member, Instant now) {
        return new RosterCard(
                shifts.roster(),
                RosterCardState.PUBLISHED,
                null,
                null,
                null,
                shifts.on(shifts.today(now)),
                member ? shifts.nextOf(userId, now).orElse(null) : null,
                member ? shifts.workDaysOf(userId) : null,
                member ? shifts.weekendDaysOf(userId) : null);
    }

    private RosterCard ownerDraftCard(Roster roster, int memberCount) {
        RosterStatus status = roster.status();
        RosterCardState state =
                switch (status) {
                    case DRAFT -> RosterCardState.DRAFT;
                    case REQUESTING -> RosterCardState.REQUESTING;
                    case CHOOSING -> RosterCardState.CHOOSING;
                    case EDITING, PUBLISHED -> RosterCardState.EDITING;
                };
        Integer warnings = state == RosterCardState.DRAFT || state == RosterCardState.EDITING
                ? rosters.snapshot(roster.id())
                        .map(check::warningsOf)
                        .map(found -> found.openWarnings())
                        .orElse(0)
                : null;
        boolean requesting = state == RosterCardState.REQUESTING;
        return new RosterCard(
                roster,
                state,
                warnings,
                requesting ? memberCount : null,
                requesting ? roster.requestDeadline() : null,
                null,
                null,
                null,
                null);
    }

    private static RosterCard memberDraftCard(Roster roster) {
        boolean requesting = roster.status() == RosterStatus.REQUESTING;
        return new RosterCard(
                roster,
                requesting ? RosterCardState.REQUESTING : RosterCardState.PREPARING,
                null,
                null,
                requesting ? roster.requestDeadline() : null,
                null,
                null,
                null,
                null);
    }
}
