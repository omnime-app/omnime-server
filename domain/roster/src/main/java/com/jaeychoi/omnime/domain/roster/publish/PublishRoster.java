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
        RosterTeam team = gate.writable(userId, rosterId);
        return rosters.locked(rosterId, locked -> publish(locked, team, userId, timezone, confirmedOpenWarnings))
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
        Set<UUID> rows = snapshot.members().stream().map(RosterMember::userId).collect(Collectors.toSet());
        List<UUID> memberOrder = snapshot.members().stream()
                .filter(member -> !member.left())
                .map(RosterMember::userId)
                .toList();
        Set<UUID> members = Set.copyOf(memberOrder);
        List<RosterAssignment> next = snapshot.assignments().stream()
                .filter(cell -> rows.contains(cell.userId()))
                .toList();
        RosterDiff diff = RosterDiff.between(previous, next);
        boolean reminders = roster.remindersChangedSincePublish();

        Map<CellKey, UUID> links = new HashMap<>();
        int created = 0;
        int updated = 0;
        int removed = 0;
        for (LinkedCell kept : diff.unchanged()) {
            if (kept.cell().date().isBefore(from)) {
                // 지난날은 캘린더를 건드리지 않는다 — 이어진 일정을 그대로 잇는다.
                if (kept.scheduleId() != null) {
                    links.put(kept.cell().key(), kept.scheduleId());
                }
                continue;
            }
            // 이어진 일정이 살아 있어야 그대로 둔다 — 빠졌다 다시 들어온 멤버의 칸은 일정이 지워진 채 같은 id를 들고 있다. 앞으로 근무는
            // 근무표의 이름·장소·메모(미리 알림은 바뀌었을 때만)를 다시 싣는다.
            ShiftEntry entry = ShiftEntry.of(roster, kept.cell(), zone);
            boolean upcoming = entry.startAt().toInstant().isAfter(now);
            UUID scheduleId = kept.scheduleId();
            boolean alive = scheduleId != null
                    && (upcoming ? calendar.update(scheduleId, entry, reminders) : calendar.isAlive(scheduleId));
            if (alive) {
                links.put(kept.cell().key(), scheduleId);
            } else if (create(roster, kept.cell(), zone, links)) {
                created++;
            }
        }
        for (RosterDiff.Changed change : diff.changed()) {
            if (change.after().date().isBefore(from)) {
                continue;
            }
            UUID scheduleId = change.before().scheduleId();
            ShiftEntry entry = ShiftEntry.of(roster, change.after(), zone);
            if (scheduleId != null && calendar.update(scheduleId, entry, reminders)) {
                links.put(change.after().key(), scheduleId);
                updated++;
            } else if (create(roster, change.after(), zone, links)) {
                created++;
            }
        }
        for (RosterAssignment cell : diff.added()) {
            if (cell.date().isBefore(from)) {
                continue;
            }
            if (create(roster, cell, zone, links)) {
                created++;
            }
        }
        for (LinkedCell gone : diff.removed()) {
            if (gone.scheduleId() == null || gone.cell().date().isBefore(from)) {
                continue;
            }
            boolean leftRoster = !members.contains(gone.cell().userId());
            boolean started = !ShiftEntry.of(roster, gone.cell(), zone)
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
        List<RosterNotice> notices = notices(diff, roster, firstTime, memberOrder, team, userId);
        if (!notices.isEmpty()) {
            events.announce(
                    new RosterAnnouncement(roster.id(), roster.teamId(), roster.title(), revision, userId, notices));
        }
        Roster published = locked.snapshot().roster();
        return new PublishedRoster(published, openWarnings, created, updated, removed, notices.size());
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
                .map(RosterMember::userId)
                .collect(Collectors.toSet());
        Map<MemberDay, Set<String>> draft = new HashMap<>();
        snapshot.assignments().stream()
                .filter(cell -> cell.date().isBefore(from) && rows.contains(cell.userId()))
                .forEach(
                        cell -> draft.computeIfAbsent(new MemberDay(cell.userId(), cell.date()), any -> new HashSet<>())
                                .add(slotOf(cell)));
        Map<MemberDay, List<RosterAssignment>> published = new HashMap<>();
        previous.stream()
                .map(LinkedCell::cell)
                .filter(cell -> cell.date().isBefore(from) && rows.contains(cell.userId()))
                .forEach(cell -> published
                        .computeIfAbsent(new MemberDay(cell.userId(), cell.date()), any -> new ArrayList<>())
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

    private boolean create(Roster roster, RosterAssignment cell, ZoneId zone, Map<CellKey, UUID> links) {
        Optional<UUID> made = calendar.create(ShiftEntry.of(roster, cell, zone));
        made.ifPresent(scheduleId -> links.put(cell.key(), scheduleId));
        return made.isPresent();
    }

    private static List<RosterNotice> notices(
            RosterDiff diff, Roster roster, Set<UUID> firstTime, List<UUID> members, RosterTeam team, UUID actor) {
        List<RosterNotice> notices = new ArrayList<>();
        Map<UUID, List<ShiftDayChange>> changes = diff.dayChanges(roster.rules());
        for (UUID member : members) {
            if (member.equals(actor) || !team.memberIds().contains(member)) {
                continue;
            }
            if (firstTime.contains(member)) {
                notices.add(new RosterNotice(member, RosterNotice.Kind.PUBLISHED, diff.workDaysOf(member), List.of()));
            } else if (changes.containsKey(member)) {
                notices.add(new RosterNotice(member, RosterNotice.Kind.CHANGED, 0, changes.get(member)));
            }
        }
        diff.previousUsers().stream()
                .filter(user -> !members.contains(user)
                        && !user.equals(actor)
                        && team.memberIds().contains(user))
                .sorted()
                .forEach(user -> notices.add(new RosterNotice(user, RosterNotice.Kind.REMOVED, 0, List.of())));
        return notices;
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
