package com.jaeychoi.omnime.domain.roster.publish;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.LockedRoster;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;

import lombok.RequiredArgsConstructor;

/**
 * 근무표를 게시한다(모임장만, 설계 2·4·6절). 다듬기 revision({@code published_revision + 1})이 게시 revision이 되고, 다음 다듬기는 게시한
 * 칸으로 채운 그다음 revision에 쓴다 — 게시 뒤 편집도 같은 길이다. 게시된 revision은 지우지 않는다.
 *
 * <p><b>확인은 서버가 다시 센다.</b> 허용되지 않은 경고가 있으면 게시는 되지만 앱이 보여 준 "규칙을 어긴 칸이 N개"를 함께 받아야 하고, 그
 * 수가 잠근 근무표로 다시 센 수와 다르면(그사이 다듬기가 바뀌었다) 지금 수와 함께 409다. 경고가 없으면 확인이 필요 없다.
 *
 * <p><b>캘린더는 두 revision의 차이만 탄다</b>(4절 A, {@link RosterDiff}). 새 칸은 근무 일정을 만들고, 포지션만 바뀐 칸은 이름을 고치고,
 * 빠진 칸은 지움 표시한다. 사람·날·근무가 바뀐 칸은 빠진 칸 + 새 칸이다. 근무표에서 빠진 멤버의 지난 근무는 남긴다(그날 일했다) — 앞으로의
 * 근무만 지운다. 모임을 떠난 멤버의 칸은 일정을 만들지 않는다. 그대로인 칸도 이어진 일정이 살아 있는지 보고 없으면 다시 만든다(빠졌다 다시
 * 들어온 멤버). 앞으로 근무에는 근무표의 이름·장소·메모를 다시 싣고, 근무표의 미리 알림이 지난 게시와 달라졌을 때만 미리 알림도 덮는다(멤버가
 * 자기 근무에서 바꾼 알림을 지킨다).
 *
 * <p><b>지난날은 다시 게시하지 않는다</b>(사용자 10-30 "지난날은 수정되면 안 된다") — 게시된 적이 있는 근무표에서 근무표 시간대의 오늘보다
 * 앞선 날은 근무 일정을 만들지도 고치지도 지우지도 않고, "바뀌었어요"에도 들지 않는다. 오늘이던 날에 고친 칸이 게시 전에 지난날이 되면 다듬기의
 * 그날을 게시된 칸으로 되돌린 뒤 게시한다. 오늘은 바꿀 수 있다.
 *
 * <p><b>알림은 한 사람에게 게시 한 번에 한 통</b>(6절). 처음 든 멤버는 "올라왔어요", 근무가 바뀐 멤버는 "바뀌었어요", 빠진 멤버는 "빠졌어요".
 * 모임장(게시한 사람)과 이제 모임 멤버가 아닌 사람에게는 보내지 않는다. 커밋 뒤에 보내는 것은 {@link RosterEvents} 구현의 몫이다.
 *
 * <p><b>임시 멤버</b>(임시 멤버 서버 2)의 칸은 게시본에 들어 표에 보이지만 캘린더 일정·알림이 없다 — 받을 회원이 없다. 칸 바꾸기·근무 바꾸기
 * 반영({@link #applyChange})도 같다.
 */
@RequiredArgsConstructor
public class PublishRoster {

    private final Rosters rosters;
    private final RosterGate gate;
    private final CheckRoster check;
    private final RosterCalendar calendar;
    private final RosterEvents events;
    private final Clock clock;

    /**
     * @param timezone 처음 게시할 때의 시간대(IANA). 이미 정해진 근무표면 보지 않는다
     * @param confirmedOpenWarnings 확인 창이 보여 준 허용되지 않은 경고 수. 경고가 없으면 비워도 된다
     * @throws RosterStateException 다듬기나 게시 뒤 편집이 아니다(409)
     * @throws RosterWarningsUnconfirmedException 경고 수를 확인받지 않았거나 그사이 바뀌었다(409)
     * @throws InvalidRosterException 처음 게시인데 시간대가 없거나 모르는 시간대다(400)
     */
    public PublishedRoster publish(UUID userId, UUID rosterId, String timezone, Integer confirmedOpenWarnings) {
        gate.writable(userId, rosterId);
        return rosters.locked(
                        rosterId,
                        locked -> publish(
                                locked, gate.writable(userId, rosterId), userId, timezone, confirmedOpenWarnings))
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    private PublishedRoster publish(
            LockedRoster locked, RosterTeam team, UUID userId, String timezone, Integer confirmedOpenWarnings) {
        RosterSnapshot snapshot = locked.snapshot();
        Roster roster = snapshot.roster();
        if (roster.status() != RosterStatus.EDITING && roster.status() != RosterStatus.PUBLISHED) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_PUBLISHABLE);
        }
        // 확인은 모임장이 본 다듬기 그대로 센다 — 지난날을 게시된 칸으로 되돌리는 것은 그 뒤다(그날은 이미 게시된 대로라 새로 확인할 것이 없다).
        int openWarnings = check.warningsOf(snapshot).openWarnings();
        if (openWarnings > 0 && (confirmedOpenWarnings == null || confirmedOpenWarnings != openWarnings)) {
            throw new RosterWarningsUnconfirmedException(roster.id(), openWarnings);
        }
        Instant now = clock.instant();
        LocalDate from = roster.firstChangeableDay(now);
        List<LinkedCell> previous = roster.isPublished() ? locked.linkedCells(roster.publishedRevision()) : List.of();
        if (keepPastAsPublished(locked, snapshot, previous, from, now)) {
            snapshot = locked.snapshot();
        }
        ZoneId zone = roster.timezone() != null ? roster.timezone() : zoneOf(timezone);
        int revision = roster.draftRevision();
        Map<UUID, UUID> accounts = accountsOf(snapshot);
        List<RosterMember> memberOrder =
                snapshot.members().stream().filter(member -> !member.left()).toList();
        Set<UUID> members = memberOrder.stream().map(RosterMember::memberId).collect(Collectors.toSet());
        Set<UUID> rows = snapshot.members().stream().map(RosterMember::memberId).collect(Collectors.toSet());
        // 임시 멤버의 칸도 게시본에 든다(표에 보인다) — 캘린더 일정·알림만 없다(회원 번호가 없다, {@code accounts}에 들지 않는다).
        List<RosterAssignment> next = snapshot.assignments().stream()
                .filter(cell -> rows.contains(cell.memberId()))
                .toList();
        RosterDiff diff = RosterDiff.between(previous, next);
        boolean reminders = roster.remindersChangedSincePublish();
        Map<CellKey, UUID> retired = locked.retiredSchedules();

        Map<CellKey, UUID> links = new HashMap<>();
        int created = 0;
        int updated = 0;
        int removed = 0;
        for (LinkedCell kept : diff.unchanged()) {
            if (!accounts.containsKey(kept.cell().memberId())) {
                continue;
            }
            if (kept.cell().date().isBefore(from)) {
                // 지난날은 캘린더를 건드리지 않는다 — 이어진 일정을 그대로 잇는다.
                if (kept.scheduleId() != null) {
                    links.put(kept.cell().key(), kept.scheduleId());
                }
                continue;
            }
            // 이어진 일정이 살아 있어야 그대로 둔다 — 빠졌다 다시 들어온 멤버의 칸은 일정이 지워진 채 같은 id를 들고 있다. 앞으로 근무는
            // 근무표의 이름·장소·메모(미리 알림은 바뀌었을 때만)를 다시 싣는다.
            ShiftEntry entry =
                    ShiftEntry.of(roster, kept.cell(), accounts.get(kept.cell().memberId()), zone);
            boolean upcoming = entry.startAt().toInstant().isAfter(now);
            UUID scheduleId = kept.scheduleId();
            boolean alive = scheduleId != null
                    && (upcoming ? calendar.update(scheduleId, entry, reminders) : calendar.isAlive(scheduleId));
            if (alive) {
                links.put(kept.cell().key(), scheduleId);
            } else if (relink(roster, kept.cell(), accounts, zone, retired, reminders, now, links)) {
                updated++;
            } else if (create(roster, kept.cell(), accounts, zone, links)) {
                created++;
            }
        }
        for (RosterDiff.Changed change : diff.changed()) {
            if (change.after().date().isBefore(from)
                    || !accounts.containsKey(change.after().memberId())) {
                continue;
            }
            UUID scheduleId = change.before().scheduleId();
            ShiftEntry entry = ShiftEntry.of(
                    roster, change.after(), accounts.get(change.after().memberId()), zone);
            if (scheduleId != null && calendar.update(scheduleId, entry, reminders)) {
                links.put(change.after().key(), scheduleId);
                updated++;
            } else if (relink(roster, change.after(), accounts, zone, retired, reminders, now, links)) {
                updated++;
            } else if (create(roster, change.after(), accounts, zone, links)) {
                created++;
            }
        }
        for (RosterAssignment cell : diff.added()) {
            if (cell.date().isBefore(from) || !accounts.containsKey(cell.memberId())) {
                continue;
            }
            if (relink(roster, cell, accounts, zone, retired, reminders, now, links)) {
                updated++;
            } else if (create(roster, cell, accounts, zone, links)) {
                created++;
            }
        }
        for (LinkedCell gone : diff.removed()) {
            if (gone.scheduleId() == null || gone.cell().date().isBefore(from)) {
                continue;
            }
            boolean leftRoster = !members.contains(gone.cell().memberId());
            boolean started = !ShiftEntry.of(
                            roster, gone.cell(), accounts.get(gone.cell().memberId()), zone)
                    .startAt()
                    .toInstant()
                    .isAfter(now);
            if (leftRoster && started) {
                continue;
            }
            if (calendar.remove(gone.scheduleId(), userId)) {
                removed++;
            }
        }

        locked.publish(revision, zone, links, roster.details().reminderMinutesBefore(), now);
        Set<UUID> firstTime = locked.markMembersPublished(revision);
        List<RosterNotice> notices = notices(diff, roster, firstTime, memberOrder, accounts, team, userId);
        if (!notices.isEmpty()) {
            events.announce(
                    new RosterAnnouncement(roster.id(), roster.teamId(), roster.title(), revision, userId, notices));
        }
        Roster published = locked.snapshot().roster();
        return new PublishedRoster(published, openWarnings, created, updated, removed, notices.size());
    }

    /**
     * 게시본에 바꿈 하나만 얹어 다시 게시한다(근무 바꾸기의 반영, 근무 바꾸기 서버 설계 4절). 부르는 쪽이 근무표를 잠근 트랜잭션 안에서, 바꿈이
     * 지금 게시본에 맞는지(빠지는 칸이 그대로 있고 들어오는 칸이 비어 있는지)를 본 뒤에 부른다.
     *
     * <ul>
     *   <li>새 게시 revision은 지금 게시본 + 바꿈이다. 캘린더는 바뀐 칸만 탄다 — 빠진 칸의 근무 일정은 지우고 들어온 칸은 근무 일정을 새로
     *       만든다(근무표의 미리 알림). 그대로인 칸은 일정을 그대로 잇고 건드리지 않는다 — 두 사람 캘린더만 바뀐다.
     *   <li>들어온 칸에 {@code swapId}를 남긴다 — 게시된 표의 "바뀐 칸". 앞서 바뀐 칸의 표시는 그대로 옮긴다.
     *   <li>모임장이 다듬던 초안(다음 다듬기)에도 같은 바꿈을 얹는다. 초안에서 바뀌는 사람 × 날을 하나라도 이미 게시본과 다르게 고쳤으면 초안은
     *       통째로 그대로 두고(W1, 초안이 이긴다 — 반쪽만 얹으면 두 사람 중 하나만 바뀐 초안이 된다) 결과에 적는다.
     *   <li>지난날은 바꾸지 않는다 — 바꿈에 지난날 칸이 있으면 409 {@code ROSTER_DAY_PASSED}(마감이 근무 시작 전이라 부르는 쪽이 먼저 막는다).
     * </ul>
     *
     * 알림은 보내지 않는다 — 근무 바꾸기의 알림은 그쪽 몫이다.
     *
     * @param actor 지운 근무 일정에 적을 사람
     * @throws RosterStateException 게시된 적이 없거나({@code NOT_PUBLISHED}) 지난날이다({@code DAY_PASSED})
     */
    public AppliedChange applyChange(LockedRoster locked, CellChange change, UUID swapId, UUID actor, Instant now) {
        RosterSnapshot draft = locked.snapshot();
        Roster roster = draft.roster();
        if (!roster.isPublished()) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_PUBLISHED);
        }
        LocalDate from = roster.firstChangeableDay(now);
        for (MemberDay day : change.days()) {
            if (day.date().isBefore(from)) {
                throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.DAY_PASSED);
            }
        }
        ZoneId zone = roster.timezone();
        Map<UUID, UUID> accounts = accountsOf(draft);
        List<LinkedCell> previous = locked.linkedCells(roster.publishedRevision());
        Set<CellKey> gone = change.removed().stream().map(RosterAssignment::key).collect(Collectors.toSet());
        Map<CellKey, UUID> links = new HashMap<>();
        Map<CellKey, UUID> marks = new HashMap<>();
        List<RosterAssignment> next = new ArrayList<>();
        for (LinkedCell linked : previous) {
            CellKey key = linked.cell().key();
            if (gone.contains(key)) {
                if (linked.scheduleId() != null) {
                    calendar.remove(linked.scheduleId(), actor);
                }
                continue;
            }
            next.add(linked.cell());
            if (linked.scheduleId() != null) {
                links.put(key, linked.scheduleId());
            }
            if (linked.swapId() != null) {
                marks.put(key, linked.swapId());
            }
        }
        for (RosterAssignment cell : change.added()) {
            next.add(cell);
            if (swapId != null) {
                marks.put(cell.key(), swapId);
            }
            if (!accounts.containsKey(cell.memberId())) {
                // 임시 멤버의 칸 — 캘린더 일정을 만들 사람이 없다.
                continue;
            }
            calendar.create(ShiftEntry.of(roster, cell, accounts.get(cell.memberId()), zone))
                    .ifPresent(scheduleId -> links.put(cell.key(), scheduleId));
        }

        List<RosterAssignment> published =
                previous.stream().map(LinkedCell::cell).toList();
        Set<MemberDay> days = change.days();
        boolean draftKept =
                days.stream().anyMatch(day -> !slotsOn(draft.assignments(), day).equals(slotsOn(published, day)));
        List<RosterAssignment> draftCells = draftKept
                ? List.of()
                : next.stream()
                        .filter(cell -> days.contains(new MemberDay(cell.memberId(), cell.date())))
                        .toList();
        locked.republish(roster.draftRevision(), next, links, marks, draftKept ? List.of() : days, draftCells, now);
        return new AppliedChange(roster.draftRevision(), draftKept);
    }

    /**
     * 모임장이 말로 바꾼 칸을 게시본에 바로 얹는다(Omni 근무 에이전트 Q1) — 근무 바꾸기 반영과 같은 {@link #applyChange} 길이고, 바뀐 칸 표시는
     * 남기지 않는다(근무 바꾸기가 아니다). 알림은 <b>바뀐 사람에게만</b> 한 사람 한 통(새 게시 revision의 열쇠 {@code roster:{id}:rev:{n}:{user}})
     * — 모임장(바꾼 사람)과 이제 모임 멤버가 아닌 사람에게는 보내지 않는다. 부르는 쪽이 근무표를 잠근 트랜잭션 안에서 바꿈을 검사한 뒤에 부른다.
     *
     * @param team 지금 모임 멤버 — 알림을 받을 사람을 거른다
     * @throws RosterStateException 게시된 적이 없거나 지난날이다
     */
    public AppliedChange applyEdit(LockedRoster locked, CellChange change, RosterTeam team, UUID actor, Instant now) {
        RosterSnapshot snapshot = locked.snapshot();
        Roster roster = snapshot.roster();
        Map<UUID, UUID> accounts = accountsOf(snapshot);
        List<LinkedCell> previous = locked.linkedCells(roster.publishedRevision());
        List<RosterAssignment> next =
                change.applyTo(previous.stream().map(LinkedCell::cell).toList());
        AppliedChange applied = applyChange(locked, change, null, actor, now);
        Map<UUID, List<ShiftDayChange>> changes =
                RosterDiff.between(previous, next).dayChanges(roster.rules());
        List<RosterNotice> notices = change.members().stream()
                .filter(changes::containsKey)
                .filter(member -> accounts.containsKey(member))
                .filter(member ->
                        !accounts.get(member).equals(actor) && team.memberIds().contains(accounts.get(member)))
                .map(member ->
                        new RosterNotice(accounts.get(member), RosterNotice.Kind.CHANGED, 0, changes.get(member)))
                .toList();
        if (!notices.isEmpty()) {
            events.announce(new RosterAnnouncement(
                    roster.id(), roster.teamId(), roster.title(), applied.revision(), actor, notices));
        }
        return applied;
    }

    /** 그 사람 × 날의 칸 — 근무·포지션만 견준다. */
    private static Set<String> slotsOn(List<RosterAssignment> cells, MemberDay day) {
        return cells.stream()
                .filter(cell ->
                        cell.memberId().equals(day.memberId()) && cell.date().equals(day.date()))
                .map(PublishRoster::slotOf)
                .collect(Collectors.toSet());
    }

    /**
     * 다듬기의 지난날을 게시된 칸으로 되돌린다 — 오늘이던 날에 고친 칸이 게시 전에 지난날이 되면, 그 고침은 캘린더에도 알림에도 가지 않는다.
     * 칸(근무·포지션)이 다른 날만 바꾼다. 지금 근무할 멤버만 본다 — 빠진 줄은 빠진 날부터 칸이 비워진 것이 맞고(그 앞의 칸은 바꿀 길이 없다),
     * 게시된 표에 남은 그 뒤 칸은 이번 게시에서 빠진다.
     *
     * @return 바꿨으면 참 — 다듬기를 다시 읽는다
     */
    private static boolean keepPastAsPublished(
            LockedRoster locked, RosterSnapshot snapshot, List<LinkedCell> previous, LocalDate from, Instant now) {
        Set<UUID> rows = snapshot.members().stream()
                .filter(member -> !member.left())
                .map(RosterMember::memberId)
                .collect(Collectors.toSet());
        Map<MemberDay, Set<String>> draft = new HashMap<>();
        snapshot.assignments().stream()
                .filter(cell -> cell.date().isBefore(from) && rows.contains(cell.memberId()))
                .forEach(cell -> draft.computeIfAbsent(
                                new MemberDay(cell.memberId(), cell.date()), any -> new HashSet<>())
                        .add(slotOf(cell)));
        Map<MemberDay, List<RosterAssignment>> published = new HashMap<>();
        previous.stream()
                .map(LinkedCell::cell)
                .filter(cell -> cell.date().isBefore(from) && rows.contains(cell.memberId()))
                .forEach(cell -> published
                        .computeIfAbsent(new MemberDay(cell.memberId(), cell.date()), any -> new ArrayList<>())
                        .add(cell));
        Set<MemberDay> days = new HashSet<>(draft.keySet());
        days.addAll(published.keySet());
        List<MemberDay> differing = days.stream()
                .filter(day -> !draft.getOrDefault(day, Set.of())
                        .equals(published.getOrDefault(day, List.of()).stream()
                                .map(PublishRoster::slotOf)
                                .collect(Collectors.toSet())))
                .toList();
        if (differing.isEmpty()) {
            return false;
        }
        List<RosterAssignment> cells = differing.stream()
                .flatMap(day -> published.getOrDefault(day, List.of()).stream())
                .toList();
        locked.replaceDays(snapshot.roster().draftRevision(), differing, cells, now);
        return true;
    }

    private static String slotOf(RosterAssignment cell) {
        return cell.shiftId() + "/" + Objects.toString(cell.positionId(), "");
    }

    /**
     * 게시본에서 빠졌지만 일정이 남은 칸(떠난 멤버의 이미 시작한 근무)이 같은 사람·날·근무로 다시 게시되면 새로 만들지 않고 그 일정을 다시 잇는다 —
     * 같은 날 같은 시간대 근무는 사람마다 하나다(제약 트리거). 일정이 이미 지워졌으면 잇지 않는다(새로 만든다).
     */
    private boolean relink(
            Roster roster,
            RosterAssignment cell,
            Map<UUID, UUID> accounts,
            ZoneId zone,
            Map<CellKey, UUID> retired,
            boolean reminders,
            Instant now,
            Map<CellKey, UUID> links) {
        UUID scheduleId = retired.get(cell.key());
        if (scheduleId == null || links.containsValue(scheduleId)) {
            return false;
        }
        ShiftEntry entry = ShiftEntry.of(roster, cell, accounts.get(cell.memberId()), zone);
        boolean upcoming = entry.startAt().toInstant().isAfter(now);
        boolean alive = upcoming ? calendar.update(scheduleId, entry, reminders) : calendar.isAlive(scheduleId);
        if (alive) {
            links.put(cell.key(), scheduleId);
        }
        return alive;
    }

    private boolean create(
            Roster roster, RosterAssignment cell, Map<UUID, UUID> accounts, ZoneId zone, Map<CellKey, UUID> links) {
        Optional<UUID> made = calendar.create(ShiftEntry.of(roster, cell, accounts.get(cell.memberId()), zone));
        made.ifPresent(scheduleId -> links.put(cell.key(), scheduleId));
        return made.isPresent();
    }

    /**
     * 알림은 회원에게 간다 — 칸·차이는 근무 멤버 번호로 세고, 받을 사람·모임 멤버 확인·바꾼 사람 빼기는 회원 번호로 한다. 빠진 사람 알림의
     * 차례는 회원 번호 차례다(지금과 같게).
     */
    private static List<RosterNotice> notices(
            RosterDiff diff,
            Roster roster,
            Set<UUID> firstTime,
            List<RosterMember> members,
            Map<UUID, UUID> accounts,
            RosterTeam team,
            UUID actor) {
        List<RosterNotice> notices = new ArrayList<>();
        Map<UUID, List<ShiftDayChange>> changes = diff.dayChanges(roster.rules());
        for (RosterMember member : members) {
            UUID userId = member.accountId();
            if (member.guest() || userId.equals(actor) || !team.memberIds().contains(userId)) {
                continue;
            }
            if (firstTime.contains(member.memberId())) {
                notices.add(new RosterNotice(
                        userId, RosterNotice.Kind.PUBLISHED, diff.workDaysOf(member.memberId()), List.of()));
            } else if (changes.containsKey(member.memberId())) {
                notices.add(new RosterNotice(userId, RosterNotice.Kind.CHANGED, 0, changes.get(member.memberId())));
            }
        }
        Set<UUID> working = members.stream().map(RosterMember::memberId).collect(Collectors.toSet());
        diff.previousMembers().stream()
                .filter(member -> !working.contains(member) && accounts.containsKey(member))
                .map(accounts::get)
                .filter(user -> !user.equals(actor) && team.memberIds().contains(user))
                .sorted()
                .forEach(user -> notices.add(new RosterNotice(user, RosterNotice.Kind.REMOVED, 0, List.of())));
        return notices;
    }

    /**
     * 근무 멤버 번호 → 회원 번호(빠진 줄 포함). 근무 일정의 주인과 알림을 받을 사람을 찾는다. 임시 멤버는 들지 않는다 — 들지 않은 사람의 칸에는
     * 캘린더 일정·알림이 없다.
     */
    private static Map<UUID, UUID> accountsOf(RosterSnapshot snapshot) {
        Map<UUID, UUID> accounts = new HashMap<>();
        snapshot.members().stream()
                .filter(member -> !member.guest())
                .forEach(member -> accounts.put(member.memberId(), member.accountId()));
        return accounts;
    }

    private static ZoneId zoneOf(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            throw new InvalidRosterException(Reason.TIMEZONE_REQUIRED, "the first publish needs a timezone");
        }
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException unknown) {
            throw new InvalidRosterException(Reason.INVALID_TIMEZONE, "unknown timezone");
        }
    }
}
