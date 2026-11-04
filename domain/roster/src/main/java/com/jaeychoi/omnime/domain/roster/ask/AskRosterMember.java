package com.jaeychoi.omnime.domain.roster.ask;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.LockedRoster;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestEvents;
import com.jaeychoi.omnime.domain.roster.request.RosterRequests;
import com.jaeychoi.omnime.domain.roster.solve.QueueRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.RunTrigger;

import lombok.RequiredArgsConstructor;

/**
 * 물어보기(화면 5절 "추가할 수 없어요 · 물어보기") — 모임장이 한 사람에게 칸 하나를 맡아 줄 수 있는지 묻고, 그 사람이 수락하거나 거절한다.
 *
 * <ul>
 *   <li>묻기 — 모임장만, 다듬기·게시 뒤 편집·대안 고르기에서. 그 사람이 지금 근무할 멤버이고, 날이 기간 안이고, 근무·포지션이 근무표에 있고, 그 사람이 그
 *       포지션을 할 수 있어야 한다. 같은 칸(사람·날·근무)에 대기 중인 물어보기가 있으면 그것을 돌려준다 — 알림은 한 번이다.
 *   <li>수락 — 그 칸이 다듬기 revision에 직접 고친 칸으로 들어간다(조건 무시 표시 없이, 그날 다른 근무는 그대로). 그날의 "안 돼요"는
 *       신청에서 빠진다(지움 표시). 모임장에게 알린다. 대안 고르기에서는 같은 트랜잭션에 대안 다섯 계산을 저절로 싣는다(화면 4-1 ② "응답이
 *       오면 다시 계산") — 그 칸을 고정하고(직접 고친 칸 남기기), 아직 부족한 칸이 있으면 풀지 않고 부족을 다시 적는다. 다듬기·게시 뒤
 *       편집에서는 칸만 넣는다.
 *   <li>거절 — 모임장에게 알린다.
 * </ul>
 *
 * 답은 대기 중일 때 한 번뿐이다(409 {@code ROSTER_ASK_CLOSED}). 답할 때 그 사람이 근무표에서 빠졌거나 근무표가 다듬기 밖이거나 그날이
 * 지났으면(게시된 근무표의 지난날 — 바꿀 수 없다) 물어보기를 닫는다(CANCELLED).
 */
@RequiredArgsConstructor
public class AskRosterMember {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterTeams teams;
    private final RosterAsks asks;
    private final RosterRequests requests;
    private final RosterRequestEvents events;
    private final QueueRosterSolve solve;
    private final Clock clock;

    /** @param positionId 포지션 없는 근무 규칙이면 비어 있다 */
    public record NewAsk(UUID userId, LocalDate date, String shiftId, String positionId) {}

    /**
     * @throws RosterStateException 다듬기·게시 뒤 편집·대안 고르기가 아니다({@code NOT_EDITING}), 지난날이다({@code DAY_PASSED})
     * @throws InvalidRosterException 근무할 멤버가 아니거나 칸이 근무표에 없거나 그 포지션을 할 수 없다
     */
    public RosterAsk ask(UUID ownerId, UUID rosterId, NewAsk input) {
        gate.writable(ownerId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(ownerId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireEditing(snapshot.roster());
                    RosterMember member = activeMember(snapshot, input.userId())
                            .orElseThrow(() -> new InvalidRosterException(
                                    Reason.NOT_ROSTER_MEMBER, "not a member of this roster"));
                    requireCell(roster, input.date(), input.shiftId(), input.positionId());
                    roster.requireNotPast(input.date(), now);
                    if (!member.canDo(input.positionId())) {
                        throw new InvalidRosterException(
                                Reason.POSITION_NOT_ALLOWED, "the member cannot work this position");
                    }
                    return asks.pending(rosterId, input.userId(), input.date(), input.shiftId())
                            .orElseGet(() -> {
                                RosterAsk ask = RosterAsk.create(
                                        rosterId,
                                        input.userId(),
                                        input.date(),
                                        input.shiftId(),
                                        input.positionId(),
                                        ownerId,
                                        now);
                                asks.insert(ask);
                                events.asked(roster, ask);
                                return ask;
                            });
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /** 근무표의 물어보기(모임장), 최근 것부터. */
    public List<RosterAsk> list(UUID ownerId, UUID rosterId) {
        gate.readable(ownerId, rosterId);
        return asks.listByRoster(rosterId);
    }

    /**
     * 내게 온 대기 중인 물어보기(Omni "24일 맡을게", 2026-10-30) — 이 모임에서 내가 지금 근무할 멤버인 근무표의 것만, 날짜 차례. 지난날의 것도
     * 싣는다 — 답하면 닫히니 부르는 쪽이 지난날인지 보고 말한다({@link Roster#isPastDay}).
     *
     * @throws RuntimeException 모임 멤버가 아니다(모임 쪽 예외 그대로)
     */
    public List<AskView> pendingFor(UUID userId, UUID teamId) {
        teams.requireMember(userId, teamId);
        List<AskView> found = new ArrayList<>();
        for (UUID rosterId : rosters.rostersWithMember(teamId, userId)) {
            Optional<Roster> roster = rosters.find(rosterId);
            if (roster.isEmpty()) {
                continue;
            }
            asks.listByRoster(rosterId).stream()
                    .filter(ask -> ask.userId().equals(userId) && ask.pending())
                    .forEach(ask -> found.add(new AskView(ask, roster.get())));
        }
        found.sort(Comparator.comparing((AskView view) -> view.ask().date())
                .thenComparing(view -> view.ask().createdAt()));
        return found;
    }

    /** 물어본 사람이 보는 물어보기. @throws RosterAskNotFoundException 내게 온 것이 아니거나 근무표가 없다 */
    public AskView view(UUID userId, UUID askId) {
        RosterAsk ask = mine(userId, askId);
        Roster roster = rosters.find(ask.rosterId()).orElseThrow(() -> new RosterAskNotFoundException(askId));
        return new AskView(ask, roster);
    }

    /** @throws RosterStateException 이미 답했거나 닫혔다({@code ROSTER_ASK_CLOSED}) */
    public RosterAsk accept(UUID userId, UUID askId) {
        return answer(userId, askId, AskStatus.ACCEPTED);
    }

    /** @throws RosterStateException 이미 답했거나 닫혔다({@code ROSTER_ASK_CLOSED}) */
    public RosterAsk decline(UUID userId, UUID askId) {
        return answer(userId, askId, AskStatus.DECLINED);
    }

    /** 끝난 모임에서는 답하지 못한다(410) — 잠근 뒤 모임을 한 번 더 본다(그사이 끝났을 수 있다). */
    private RosterAsk answer(UUID userId, UUID askId, AskStatus answer) {
        RosterAsk asked = mine(userId, askId);
        UUID teamId = rosters.find(asked.rosterId())
                .orElseThrow(() -> new RosterAskNotFoundException(askId))
                .teamId();
        teams.requireActiveMember(userId, teamId);
        Instant now = clock.instant();
        // 닫을 때도 그 닫힘은 남아야 한다 — 잠금 안에서 예외를 던지면 되돌려지므로 결과를 들고 나와 밖에서 던진다.
        Outcome outcome = rosters.locked(asked.rosterId(), locked -> {
                    teams.requireActiveMember(userId, teamId);
                    RosterAsk current = asks.find(askId).orElseThrow(() -> new RosterAskNotFoundException(askId));
                    if (!current.pending()) {
                        return new Outcome(current, false);
                    }
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = snapshot.roster();
                    boolean stillAskable = activeMember(snapshot, userId).isPresent()
                            && askable(roster.status())
                            && roster.contains(current.date())
                            && !roster.isPastDay(current.date(), now)
                            && roster.rules().shifts().stream()
                                    .anyMatch(shift -> shift.id().equals(current.shiftId()));
                    if (!stillAskable) {
                        asks.answer(askId, AskStatus.CANCELLED, now);
                        return new Outcome(current.answered(AskStatus.CANCELLED, now), false);
                    }
                    if (!asks.answer(askId, answer, now)) {
                        return new Outcome(current, false);
                    }
                    if (answer == AskStatus.ACCEPTED) {
                        UUID memberId =
                                activeMember(snapshot, userId).orElseThrow().memberId();
                        assign(locked, snapshot, memberId, current, now);
                        requests.withdrawDay(roster.id(), memberId, current.date(), RequestKind.UNAVAILABLE, now);
                        if (roster.status() == RosterStatus.CHOOSING) {
                            // 대안 고르기의 "다시 묻기" — 응답이 오면 다시 계산한다(화면 4-1 ②). 같은 트랜잭션에 싣는다.
                            solve.autoSolve(locked.snapshot(), RunTrigger.ASK_ACCEPTED, null, now);
                        }
                    }
                    RosterAsk answered = current.answered(answer, now);
                    events.answered(roster, answered);
                    return new Outcome(answered, true);
                })
                .orElseThrow(() -> new RosterAskNotFoundException(askId));
        if (!outcome.answered()) {
            throw new RosterStateException(
                    asked.rosterId(), RosterStatus.EDITING, RosterStateException.Reason.ASK_CLOSED);
        }
        return outcome.ask();
    }

    /**
     * 물어볼 수 있는 상태 — 다듬기·게시 뒤 편집, 그리고 대안 고르기(화면 4-1 ② "“안 돼요”를 낸 멤버에게 다시 묻기"). 대안 고르기에서 수락한 칸도
     * 다듬기 revision에 직접 고친 칸(MANUAL)으로 들어간다 — 수락이 저절로 싣는 대안 다섯 계산이 "직접 고친 칸 남기기"로 그 칸을 고정한다.
     */
    private static boolean askable(RosterStatus status) {
        return status == RosterStatus.EDITING || status == RosterStatus.PUBLISHED || status == RosterStatus.CHOOSING;
    }

    /** @param answered 이번에 답했다 — 거짓이면 이미 답했거나 닫혔다(닫은 것은 남긴다) */
    private record Outcome(RosterAsk ask, boolean answered) {}

    /**
     * 그 사람의 그날 칸 중 같은 근무를 이 칸으로 바꾼다 — 그날 다른 근무는 그대로. 물어보기는 회원에게 가고(roster_asks.user_id), 칸은 그
     * 회원의 근무 멤버 번호로 들어간다.
     */
    private static void assign(
            LockedRoster locked, RosterSnapshot snapshot, UUID memberId, RosterAsk ask, Instant now) {
        Roster roster = snapshot.roster();
        List<RosterAssignment> day = new ArrayList<>(snapshot.assignments().stream()
                .filter(cell -> cell.memberId().equals(memberId)
                        && cell.date().equals(ask.date())
                        && !cell.shiftId().equals(ask.shiftId()))
                .toList());
        day.add(RosterAssignment.manual(memberId, ask.date(), ask.shiftId(), ask.positionId()));
        locked.replaceDays(roster.draftRevision(), List.of(new MemberDay(memberId, ask.date())), day, now);
    }

    private RosterAsk mine(UUID userId, UUID askId) {
        RosterAsk ask = asks.find(askId)
                .filter(found -> found.userId().equals(userId))
                .orElseThrow(() -> new RosterAskNotFoundException(askId));
        Roster roster = rosters.find(ask.rosterId()).orElseThrow(() -> new RosterAskNotFoundException(askId));
        teams.requireMember(userId, roster.teamId());
        return ask;
    }

    /** 이 회원의 지금 근무할 멤버 줄. */
    private static Optional<RosterMember> activeMember(RosterSnapshot snapshot, UUID userId) {
        return snapshot.memberOf(userId).filter(member -> !member.left());
    }

    private static Roster requireEditing(Roster roster) {
        if (!askable(roster.status())) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_EDITING);
        }
        return roster;
    }

    private static void requireCell(Roster roster, LocalDate date, String shiftId, String positionId) {
        if (date == null || !roster.contains(date)) {
            throw new InvalidRosterException(Reason.DATE_OUTSIDE_PERIOD, "date is outside the roster period");
        }
        if (shiftId == null
                || roster.rules().shifts().stream()
                        .noneMatch(shift -> shift.id().equals(shiftId))) {
            throw new InvalidRosterException(Reason.UNKNOWN_SHIFT, "unknown shift");
        }
        boolean positionOk = roster.rules().hasPositions()
                ? positionId != null && roster.rules().position(positionId).isPresent()
                : positionId == null;
        if (!positionOk) {
            throw new InvalidRosterException(Reason.UNKNOWN_POSITION, "unknown position");
        }
    }
}
