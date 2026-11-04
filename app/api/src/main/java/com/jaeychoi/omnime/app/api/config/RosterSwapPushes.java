package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.swap.RosterBlocks;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents;
import com.jaeychoi.omnime.domain.roster.swap.SwapCell;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 근무 바꾸기 알림(근무 바꾸기 서버 설계 6절, 화면 기획 5절·2-2절의 문구 그대로). 갈래는 {@link NotificationCategory#TEAM}, 제목은 모임
 * 이름이다({@link RosterPushes}와 같다). 열쇠는 {@link NotificationKey#rosterSwap} — 요청·소식·받는 사람마다 한 통.
 *
 * <table>
 *   <caption>소식 · 받는 사람 · 본문</caption>
 *   <tr><td>request</td><td>상대</td><td>맞교환 "민지님이 근무를 바꾸자고 해요." · 넘기기 "민지님이 근무를 맡아 달라고 해요."</td></tr>
 *   <tr><td>invite</td><td>물은 사람 모두</td><td>"12월 12일(토) 오픈을 맡아 줄 수 있나요?"</td></tr>
 *   <tr><td>accepted</td><td>요청한 사람</td><td>맞교환 "서연님이 근무 바꾸기를 수락했어요." · 넘기기 "지훈님이 근무를 맡기로 했어요."</td></tr>
 *   <tr><td>taken</td><td>요청한 사람</td><td>"준호님이 맡기로 했어요." — 대신할 사람 찾기가 승인을 기다릴 때만</td></tr>
 *   <tr><td>approval</td><td>모임장</td><td>"민지·서연 근무 바꾸기 승인을 기다려요."</td></tr>
 *   <tr><td>applied</td><td>두 사람·모임장</td><td>"근무가 바뀌었어요. 12월 12일(토) 오픈 → 마감." · 내놓은
 *       사람 "근무가 넘어갔어요. 12월 12일(토) 오픈 → 쉬는 날." · 모임장 "민지·서연 근무 바꾸기가 반영됐어요."</td></tr>
 *   <tr><td>draft-kept</td><td>모임장</td><td>"근무 바꾸기가 반영됐는데 초안의 같은 칸은 그대로 뒀어요."(W1)</td></tr>
 *   <tr><td>declined</td><td>요청한 사람</td><td>"서연님이 근무를 바꾸기 어렵대요." · "지훈님이 맡기 어렵대요." · 모두 어려워요
 *       "대신할 사람을 찾지 못했어요."</td></tr>
 *   <tr><td>rejected</td><td>두 사람</td><td>"모임장이 근무 바꾸기를 거절했어요. 근무는 그대로예요."</td></tr>
 *   <tr><td>cancelled</td><td>취소하지 않은 쪽</td><td>"민지님이 근무 바꾸기를 취소했어요."</td></tr>
 *   <tr><td>expired</td><td>두 사람</td><td>"시간이 지나 근무 바꾸기가 닫혔어요." · 아무도 맡지 않은 대신할 사람 찾기 "대신할 사람을 찾지
 *       못했어요."</td></tr>
 *   <tr><td>stale</td><td>두 사람</td><td>"근무표가 바뀌어 근무 바꾸기가 닫혔어요." — 근무표를 지워 닫힌 것은 보내지 않는다</td></tr>
 *   <tr><td>owner-alert</td><td>모임장</td><td>"민지님이 12월 12일(토) 오픈을 대신할 사람을 찾지 못했어요."</td></tr>
 * </table>
 *
 * <p>{@code data}: {@code type: roster_swap}, {@code swapId}, {@code rosterId}, {@code teamId}, {@code event}(위 소식 — 열쇠의
 * 그 자리와 같다). 물을 사람이 0명이라 요청이 없는 모임장 알림만 {@code type: roster_swap_no_candidates}이고 swapId 대신 {@code userId}·{@code
 * date}·{@code shiftId}를 싣는다 — "민지님이 12월 12일(토) 오픈을 대신할 사람을 찾고 있어요."(열쇠 {@link NotificationKey#rosterSwapCall}).
 *
 * <p><b>한 일을 한 사람에게는 보내지 않는다</b> — 수락하자마자 반영되면 수락한 사람, 모임장이 승인해 반영되면 모임장은 반영 알림을 받지 않는다. <b>같은
 * 순간에 같은 뜻을 두 번 보내지 않는다</b> — 대신할 사람 찾기를 맡으면 {@link #taken} 뒤에 늘 승인 대기나 반영이 따르므로 요청한 사람에게는 그쪽
 * 하나만 간다("준호님이 맡기로 했어요." 또는 "근무가 넘어갔어요.").
 *
 * <p><b>이름</b>: 멤버에게 가는 문구는 그 요청의 상대 이름만 싣는다 — 차단 관계인 두 사람 사이에는 요청이 생기지 않는다. 요청 뒤에 차단했으면 거절·취소
 * 알림은 이름 없이 "근무 바꾸기가 닫혔어요."다. 모임장에게 가는 문구는 늘 이름을 싣는다(공과 사). <b>차단 관계로 알림을 거르지 않는다</b> — 근무표
 * 알림은 일의 알림이다. 모임을 떠난 사람에게는 보내지 않는다. 이름은 트랜잭션 안에서 읽고, 커밋된 뒤에만 보낸다. 사용자가 쓴 글은 로그에 남기지 않는다.
 * 보내다 실패해도 일은 그대로다.
 */
@Slf4j
@RequiredArgsConstructor
final class RosterSwapPushes implements RosterSwapEvents {

    static final String TYPE = "roster_swap";
    static final String NO_CANDIDATES_TYPE = "roster_swap_no_candidates";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M월 d일(E)", Locale.KOREAN);
    private static final String CLOSED = "근무 바꾸기가 닫혔어요";

    /** 소식 — 알림 열쇠와 {@code data.event}의 이름. */
    enum Event {
        REQUEST("request"),
        INVITE("invite"),
        ACCEPTED("accepted"),
        TAKEN("taken"),
        APPROVAL("approval"),
        APPLIED("applied"),
        DRAFT_KEPT("draft-kept"),
        DECLINED("declined"),
        REJECTED("rejected"),
        CANCELLED("cancelled"),
        EXPIRED("expired"),
        STALE("stale"),
        OWNER_ALERT("owner-alert");

        private final String token;

        Event(String token) {
            this.token = token;
        }

        String token() {
            return token;
        }
    }

    private final SendPushNotification push;
    private final TeamDirectory teams;
    private final ScheduleMembers members;
    private final Rosters rosters;
    private final RosterBlocks blocks;
    private final AfterCommit afterCommit;

    @Override
    public void requested(Roster roster, RosterSwap swap) {
        if (swap.targetId() == null) {
            return;
        }
        Team team = teamOf(roster);
        String requester = nameOf(swap.requesterId());
        String body = swap.kind() == SwapKind.SWAP ? requester + "님이 근무를 바꾸자고 해요" : requester + "님이 근무를 맡아 달라고 해요";
        send(team, roster, swap, Event.REQUEST, List.of(swap.targetId()), body);
    }

    @Override
    public void invited(Roster roster, RosterSwap swap, List<UUID> invitees) {
        send(teamOf(roster), roster, swap, Event.INVITE, invitees, cellOf(roster, swap.fromCell()) + " 맡아 줄 수 있나요?");
    }

    /** 늘 승인 대기({@link #awaitingApproval})나 반영({@link #applied})이 같은 트랜잭션에서 따른다 — 요청한 사람에게는 그쪽이 한 통을 보낸다. */
    @Override
    public void taken(Roster roster, RosterSwap swap) {}

    @Override
    public void awaitingApproval(Roster roster, RosterSwap swap) {
        Team team = teamOf(roster);
        String target = nameOf(swap.targetId());
        switch (swap.kind()) {
            case SWAP -> send(
                    team, roster, swap, Event.ACCEPTED, List.of(swap.requesterId()), target + "님이 근무 바꾸기를 수락했어요");
            case GIVE -> send(
                    team, roster, swap, Event.ACCEPTED, List.of(swap.requesterId()), target + "님이 근무를 맡기로 했어요");
            case OPEN_CALL -> send(team, roster, swap, Event.TAKEN, List.of(swap.requesterId()), target + "님이 맡기로 했어요");
        }
        team.owner()
                .filter(owner -> !swap.involves(owner))
                .ifPresent(owner ->
                        send(team, roster, swap, Event.APPROVAL, List.of(owner), pairOf(swap) + " 근무 바꾸기 승인을 기다려요"));
    }

    /**
     * 두 사람과 모임장에게만(W5) — 각자 자기 근무가 어떻게 바뀌었는지. 한 일을 한 사람(승인한 모임장, 승인 없이 수락한 상대)에게는 보내지 않는다. 초안을
     * 그대로 뒀으면(W1) 모임장에게 한 줄을 더한다 — 승인한 모임장에게도.
     */
    @Override
    public void applied(Roster roster, RosterSwap swap) {
        Team team = teamOf(roster);
        UUID actor = swap.decidedBy() != null ? swap.decidedBy() : swap.targetId();
        Optional<RosterSnapshot> published = rosters.publishedSnapshot(roster.id());
        List<RosterAssignment> after =
                published.map(RosterSnapshot::assignments).orElse(List.of());
        // 바꿈의 칸은 근무 멤버 번호다 — 받는 사람(회원)의 근무 멤버 번호로 그 사람의 칸을 찾는다.
        MemberAccounts accounts = published.map(RosterSnapshot::accounts).orElse(MemberAccounts.NONE);
        CellChange change = published.map(swap::change).orElse(new CellChange(List.of(), List.of()));
        String handedOff = swap.kind() == SwapKind.SWAP ? "근무가 바뀌었어요. " : "근무가 넘어갔어요. ";
        for (UUID person : List.of(swap.requesterId(), swap.targetId())) {
            if (person.equals(actor)) {
                continue;
            }
            String lead = person.equals(swap.requesterId()) ? handedOff : "근무가 바뀌었어요. ";
            UUID member = accounts.memberIdOrUnmatched(person);
            send(team, roster, swap, Event.APPLIED, List.of(person), lead + changesOf(roster, member, change, after));
        }
        Optional<UUID> owner = team.owner();
        owner.filter(found -> !found.equals(actor) && !swap.involves(found))
                .ifPresent(found ->
                        send(team, roster, swap, Event.APPLIED, List.of(found), pairOf(swap) + " 근무 바꾸기가 반영됐어요"));
        if (swap.draftKept()) {
            owner.ifPresent(found ->
                    send(team, roster, swap, Event.DRAFT_KEPT, List.of(found), "근무 바꾸기가 반영됐는데 초안의 같은 칸은 그대로 뒀어요"));
        }
    }

    @Override
    public void allDeclined(Roster roster, RosterSwap swap) {
        send(teamOf(roster), roster, swap, Event.DECLINED, List.of(swap.requesterId()), "대신할 사람을 찾지 못했어요");
    }

    @Override
    public void ownerAlerted(Roster roster, RosterSwap swap) {
        Team team = teamOf(roster);
        team.owner()
                .filter(owner -> !owner.equals(swap.requesterId()))
                .ifPresent(owner -> send(
                        team,
                        roster,
                        swap,
                        Event.OWNER_ALERT,
                        List.of(owner),
                        nameOf(swap.requesterId()) + "님이 " + cellOf(roster, swap.fromCell()) + " 대신할 사람을 찾지 못했어요"));
    }

    @Override
    public void closed(Roster roster, RosterSwap swap, UUID by) {
        Team team = teamOf(roster);
        switch (swap.status()) {
            case DECLINED -> {
                UUID requester = swap.requesterId();
                String body;
                if (swap.awaitingTaker()) {
                    body = "대신할 사람을 찾지 못했어요";
                } else if (blocks.between(requester, swap.targetId())) {
                    body = CLOSED;
                } else {
                    body = nameOf(swap.targetId()) + (swap.kind() == SwapKind.SWAP ? "님이 근무를 바꾸기 어렵대요" : "님이 맡기 어렵대요");
                }
                send(team, roster, swap, Event.DECLINED, List.of(requester), body);
            }
            case REJECTED -> send(
                    team, roster, swap, Event.REJECTED, pairOf(swap, by), "모임장이 근무 바꾸기를 거절했어요. 근무는 그대로예요");
            case CANCELLED -> {
                for (UUID other : pairOf(swap, by)) {
                    String body = by == null || blocks.between(other, by) ? CLOSED : nameOf(by) + "님이 근무 바꾸기를 취소했어요";
                    send(team, roster, swap, Event.CANCELLED, List.of(other), body);
                }
            }
            case EXPIRED -> send(
                    team,
                    roster,
                    swap,
                    Event.EXPIRED,
                    pairOf(swap, null),
                    swap.awaitingTaker() ? "대신할 사람을 찾지 못했어요" : "시간이 지나 근무 바꾸기가 닫혔어요");
            case STALE -> {
                if (swap.closedReason() != RosterSwap.ClosedReason.ROSTER_DELETED) {
                    send(team, roster, swap, Event.STALE, pairOf(swap, null), "근무표가 바뀌어 근무 바꾸기가 닫혔어요");
                }
            }
            default -> {
                // 열린 상태·반영은 닫힘이 아니다 — 다른 소식이 보낸다.
            }
        }
    }

    @Override
    public void shiftOwnerAlerted(Roster roster, UUID requesterId, LocalDate date, String shiftId) {
        Team team = teamOf(roster);
        Optional<UUID> owner = team.owner().filter(found -> !found.equals(requesterId));
        if (owner.isEmpty()) {
            return;
        }
        PushNotification notice =
                noCandidatesNotice(roster, team.name(), nameOf(requesterId), requesterId, date, shiftId);
        NotificationKey key = NotificationKey.rosterSwapCall(roster.id(), requesterId, date, shiftId);
        afterCommit.run(() -> deliver(owner.get(), key, notice, roster.id()));
    }

    static PushNotification notice(Roster roster, String teamName, RosterSwap swap, Event event, String body) {
        return new PushNotification(
                titleOf(teamName),
                PushBodies.sentence(body),
                Map.of(
                        "type", TYPE,
                        "swapId", swap.id().toString(),
                        "rosterId", roster.id().toString(),
                        "teamId", roster.teamId().toString(),
                        "event", event.token()));
    }

    static PushNotification noCandidatesNotice(
            Roster roster, String teamName, String requesterName, UUID requesterId, LocalDate date, String shiftId) {
        String cell =
                DAY.format(date) + " " + new QuotedTitle(shiftNameOf(roster, shiftId)).unquotedWithObjectParticle();
        return new PushNotification(
                titleOf(teamName),
                PushBodies.sentence(requesterName + "님이 " + cell + " 대신할 사람을 찾고 있어요"),
                Map.of(
                        "type", NO_CANDIDATES_TYPE,
                        "rosterId", roster.id().toString(),
                        "teamId", roster.teamId().toString(),
                        "userId", requesterId.toString(),
                        "date", date.toString(),
                        "shiftId", shiftId));
    }

    /**
     * 그 사람(근무 멤버 번호)의 바뀐 날마다 "12월 12일(토) 오픈 → 마감" — 반영된 게시본에서 그날 근무를 읽고, 바꾸기 전은 바꿈을 되돌려 센다. 날이 여럿(다른 날끼리
     * 맞교환)이면 " · "로 잇는다. 그날 근무가 없으면 "쉬는 날".
     */
    static String changesOf(Roster roster, UUID person, CellChange change, List<RosterAssignment> after) {
        Set<LocalDate> days = new TreeSet<>();
        change.removed().stream().filter(cell -> cell.memberId().equals(person)).forEach(cell -> days.add(cell.date()));
        change.added().stream().filter(cell -> cell.memberId().equals(person)).forEach(cell -> days.add(cell.date()));
        List<String> parts = new ArrayList<>();
        for (LocalDate day : days) {
            Set<String> now = shiftIdsOf(after, person, day);
            if (now.isEmpty()) {
                // 게시본을 읽지 못했으면 바꿈만으로 센다.
                now = shiftIdsOf(change.added(), person, day);
            }
            Set<String> before = new HashSet<>(now);
            before.removeAll(shiftIdsOf(change.added(), person, day));
            before.addAll(shiftIdsOf(change.removed(), person, day));
            parts.add(DAY.format(day) + " " + sideOf(roster, before) + " → " + sideOf(roster, now));
        }
        return String.join(" · ", parts);
    }

    private static Set<String> shiftIdsOf(Collection<RosterAssignment> cells, UUID person, LocalDate day) {
        return cells.stream()
                .filter(cell -> cell.memberId().equals(person) && cell.date().equals(day))
                .map(RosterAssignment::shiftId)
                .collect(Collectors.toSet());
    }

    /** 근무 이름을 근무 규칙의 차례로. 없으면 "쉬는 날". */
    private static String sideOf(Roster roster, Set<String> shiftIds) {
        if (shiftIds.isEmpty()) {
            return RosterPushes.DAY_OFF;
        }
        List<ShiftType> order = roster.rules().shifts();
        return shiftIds.stream()
                .sorted(Comparator.comparingInt((String id) -> indexOf(order, id))
                        .thenComparing(id -> id))
                .map(id -> shiftNameOf(roster, id))
                .collect(Collectors.joining(", "));
    }

    private static int indexOf(List<ShiftType> order, String shiftId) {
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).id().equals(shiftId)) {
                return i;
            }
        }
        return order.size();
    }

    /** "12월 12일(토) 오픈을" — 근무 이름에 맞는 을/를. */
    private static String cellOf(Roster roster, SwapCell cell) {
        return DAY.format(cell.date()) + " "
                + new QuotedTitle(shiftNameOf(roster, cell.shiftId())).unquotedWithObjectParticle();
    }

    private static String shiftNameOf(Roster roster, String shiftId) {
        return roster.rules().shifts().stream()
                .filter(shift -> shift.id().equals(shiftId))
                .findFirst()
                .map(ShiftType::name)
                .orElse("근무");
    }

    private static String titleOf(String teamName) {
        QuotedTitle team = new QuotedTitle(teamName);
        return team.isBlank() ? TeamPushes.FALLBACK_TITLE : team.title();
    }

    /** "민지·서연" — 모임장에게만. */
    private String pairOf(RosterSwap swap) {
        Map<UUID, String> names = members.nicknamesOf(List.of(swap.requesterId(), swap.targetId()));
        return names.getOrDefault(swap.requesterId(), TeamPushes.UNKNOWN_NAME) + "·"
                + names.getOrDefault(swap.targetId(), TeamPushes.UNKNOWN_NAME);
    }

    /** 요청한 사람과 상대(있으면) 중 {@code by}가 아닌 사람. */
    private static List<UUID> pairOf(RosterSwap swap, UUID by) {
        List<UUID> people = new ArrayList<>();
        people.add(swap.requesterId());
        if (swap.targetId() != null) {
            people.add(swap.targetId());
        }
        people.removeIf(person -> person.equals(by));
        return people;
    }

    private String nameOf(UUID userId) {
        return members.nicknamesOf(List.of(userId)).getOrDefault(userId, TeamPushes.UNKNOWN_NAME);
    }

    /** 모임 이름과 지금 멤버 — 모임을 떠난 사람에게는 보내지 않는다. */
    private record Team(String name, Map<UUID, TeamMemberRole> roles) {

        Optional<UUID> owner() {
            return roles.entrySet().stream()
                    .filter(entry -> entry.getValue() == TeamMemberRole.OWNER)
                    .map(Map.Entry::getKey)
                    .findFirst();
        }

        boolean has(UUID userId) {
            return roles.containsKey(userId);
        }
    }

    private Team teamOf(Roster roster) {
        String name = Optional.ofNullable(
                        teams.cardsOf(List.of(roster.teamId())).get(roster.teamId()))
                .map(TeamCard::name)
                .orElse("");
        Map<UUID, TeamMemberRole> roles = new LinkedHashMap<>();
        for (TeamMembership member : teams.membersOf(roster.teamId())) {
            roles.put(member.userId(), member.role());
        }
        return new Team(name, roles);
    }

    private void send(Team team, Roster roster, RosterSwap swap, Event event, List<UUID> recipients, String body) {
        List<UUID> to = recipients.stream().filter(team::has).toList();
        if (to.isEmpty()) {
            return;
        }
        PushNotification notice = notice(roster, team.name(), swap, event, body);
        afterCommit.run(() -> to.forEach(user ->
                deliver(user, NotificationKey.rosterSwap(swap.id(), event.token(), user), notice, roster.id())));
    }

    private void deliver(UUID userId, NotificationKey key, PushNotification notice, UUID rosterId) {
        try {
            push.send(userId, NotificationCategory.TEAM, key, notice);
        } catch (RuntimeException failed) {
            log.warn("roster swap push failed: user={} roster={}: {}", userId, rosterId, failed.toString());
        }
    }
}
