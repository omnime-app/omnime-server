package com.jaeychoi.omnime.domain.schedule.conflict;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.Reconfirm;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.list.MyTeamRequest;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleRow;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

/**
 * 겹치는 내 일정 — 어떤 시간에 이미 있는 <b>내</b> 일정의 회차들. 모임 일정에 답할 때(참여 요청·다시 묻기·참여 신청)와 만들 때 같은
 * 계산을 쓴다. 부른 사람 자신의 일정만 돌려주므로 남에게 내 일정이 보이는 일은 없다.
 *
 * <p><b>내 일정</b>은 달력 목록이 읽는 그대로다 — 내가 주인인 일정과 함께하는 일정(공유받은 것·참여 중인 모임 일정). 그래서 숨긴 모임
 * 일정(삭제 대기 모임)은 목록 쿼리가 빼고, 내가 빠진 모임 일정 회차는 회차 예외처럼 지운 회차다. 여기서 더 빼는 것은 셋이다: 확인하는 그
 * 일정 자신, 성격이 할 일인 일정(할 일은 "그 시간에 있는" 일정이 아니다 — 마감이 그 시간이어도), 취소된 일정. 공휴일은 일정이 아니라
 * 처음부터 없다.
 *
 * <p><b>겹침</b>은 반열린 구간이다(끝 = 시작은 겹침이 아니다). 하루 종일은 그 일정 시간대의 날 전부로 잰다({@link ConflictSpan}).
 *
 * <p><b>확인하는 시간</b>이 반복이면 지금(시작이 더 늦으면 시작)부터 반복 끝과 상한 중 이른 때까지의 회차 전부를 본다. 상한은 회차
 * 조회({@code /v1/schedules/occurrences})의 상한과 같은 설정({@code schedule.occurrences.max-range-days})이다 — 새 숫자를 두지
 * 않는다. 반복하지 않으면 그 시간 하나(상한보다 뒤여도)다.
 *
 * <p><b>조회는 회차 수와 상관없이 고정이다.</b> 확인할 회차 전부를 감싸는 기간으로 내 일정을 한 번 읽고(소유·함께하는 쪽), 성격과 회차
 * 예외도 한 번씩 읽은 뒤 메모리에서 펼쳐 견준다. 목록 줄이 몇 개든 같다 — 줄마다 부르지 않는다.
 */
public class FindScheduleConflicts {

    /** 한 번에 돌려주는 겹침의 상한. 넘으면 {@code truncated}다. */
    public static final int MAX_CONFLICTS = 50;

    /** 내가 아직 답하는 중인 자리 — 목록 줄에 겹침을 싣는다. */
    private static final Set<MyPlace> DECIDING = EnumSet.of(MyPlace.INVITED, MyPlace.DECLINED, MyPlace.CAN_APPLY);

    /** 할 일의 성격 이름. 개인 종류의 성격과 모임 일정의 성격은 값이 같다({@link TeamCategoryType}). */
    private static final String TODO = TeamCategoryType.TODO.name();

    /**
     * 읽고 펼치는 기간의 여유. 종일 일정은 길이 없이 0시에 저장되기도 하고, 날은 보는 사람 시간대로 세지만 종일은 일정 시간대로 잰다 —
     * 시간대 차는 하루를 넘지 않으니 이틀이면 넉넉하다.
     */
    private static final Duration PAD = Duration.ofDays(2);

    private static final Comparator<ScheduleConflict> BY_START = Comparator.comparing(
                    (ScheduleConflict conflict) -> conflict.startAt().toInstant())
            .thenComparing(ScheduleConflict::scheduleId)
            .thenComparing(ScheduleConflict::at);

    private final ScheduleRepository schedules;
    private final ListScheduleOccurrences occurrences;
    private final ScheduleMembers members;
    private final int maxRangeDays;
    private final Clock clock;

    /**
     * @param schedules 함께하는 일정까지 읽는 목록 저장소({@code SchedulesWithJoined}) — 달력과 같은 "내 일정"이다
     * @param occurrences 회차 예외와 내가 빠진 회차를 읽는 곳
     * @param maxRangeDays 반복을 앞으로 며칠까지 볼까 — 회차 조회의 상한 설정 그대로
     */
    public FindScheduleConflicts(
            ScheduleRepository schedules,
            ListScheduleOccurrences occurrences,
            ScheduleMembers members,
            int maxRangeDays,
            Clock clock) {
        if (maxRangeDays < 1) {
            throw new IllegalArgumentException("maxRangeDays must be positive");
        }
        this.schedules = schedules;
        this.occurrences = occurrences;
        this.members = members;
        this.maxRangeDays = maxRangeDays;
        this.clock = clock;
    }

    /**
     * 그 시간에 겹치는 내 일정. 한 회차는 한 번만 든다 — 반복하는 시간의 여러 회차와 겹쳐도(사흘 여행과 매일 모임) 처음 겹친 회차로 한 줄이다.
     *
     * @param excludeScheduleId 확인하는 그 일정 자신(다시 묻기·이미 있는 일정). 없으면 비어 있다
     * @param zone 사용자 시간대 — 반복 회차의 날을 여기서 센다(달력과 같다)
     */
    public ScheduleConflicts find(UUID userId, ConflictTimeSpec spec, UUID excludeScheduleId, ZoneId zone) {
        Probe probe = probeOf(spec.asSchedule(userId), OccurrenceOverrides.none(), List.of(), excludeScheduleId, zone);
        List<ScheduleConflict> found = match(userId, zone, List.of(probe)).getFirst();
        boolean truncated = found.size() > MAX_CONFLICTS;
        return new ScheduleConflicts(
                truncated ? found.subList(0, MAX_CONFLICTS) : found, probe.checkedUntil(), truncated);
    }

    /**
     * 모임 일정 칸에서 내가 답하는 줄(참여 요청 받음·못 간다고 함·신청할 수 있음, 그리고 다시 묻기를 기다리는 참여 줄)마다 겹침 — 일정 id로.
     * 다른 줄은 결과에 없다. 다시 묻기는 바뀐 지금 시간으로, 회차 하나에 대한 것이면 그 회차만 본다.
     */
    public Map<UUID, ConflictSummary> ofTeamRows(UUID userId, ZoneId zone, List<TeamScheduleRow> rows) {
        List<TeamScheduleRow> deciding = rows.stream()
                .filter(row -> DECIDING.contains(row.myPlace())
                        || (row.myPlace() == MyPlace.PARTICIPANT
                                && !row.reconfirm().isEmpty()))
                .toList();
        if (deciding.isEmpty()) {
            return Map.of();
        }
        Map<UUID, OccurrenceOverrides> overrides = occurrences.overridesOf(
                deciding.stream().map(TeamScheduleRow::schedule).toList());
        List<Probe> probes = deciding.stream()
                .map(row -> probeOf(
                        row.schedule(),
                        overrides.getOrDefault(row.schedule().id(), OccurrenceOverrides.none()),
                        onlyDatesOf(row.myPlace(), row.reconfirm()),
                        row.schedule().id(),
                        zone))
                .toList();
        List<List<ScheduleConflict>> found = match(userId, zone, probes);
        Map<UUID, ConflictSummary> summaries = new LinkedHashMap<>();
        for (int index = 0; index < deciding.size(); index++) {
            summaries.put(deciding.get(index).schedule().id(), ConflictSummary.of(found.get(index)));
        }
        return summaries;
    }

    /**
     * 내가 답할 것마다 겹침 — 응답 줄 id({@code request().id()})로. 참여 요청은 그 일정 전부를, 다시 묻기는 바뀐 지금 시간을(회차 하나에
     * 대한 것이면 그 회차만) 본다.
     */
    public Map<UUID, ConflictSummary> ofTeamRequests(UUID userId, ZoneId zone, List<MyTeamRequest> items) {
        if (items.isEmpty()) {
            return Map.of();
        }
        Map<UUID, OccurrenceOverrides> overrides = occurrences.overridesOf(
                items.stream().map(MyTeamRequest::schedule).toList());
        List<Probe> probes = items.stream()
                .map(item -> probeOf(
                        item.schedule(),
                        overrides.getOrDefault(item.schedule().id(), OccurrenceOverrides.none()),
                        item.request().occurrenceDate() == null
                                ? List.of()
                                : List.of(item.request().occurrenceDate()),
                        item.schedule().id(),
                        zone))
                .toList();
        List<List<ScheduleConflict>> found = match(userId, zone, probes);
        Map<UUID, ConflictSummary> summaries = new LinkedHashMap<>();
        for (int index = 0; index < items.size(); index++) {
            summaries.put(items.get(index).request().id(), ConflictSummary.of(found.get(index)));
        }
        return summaries;
    }

    /**
     * 그 기간에 내 일정이 차지한 구간들, 시작 차례 — 시간 투표 칠하기 화면의 빗금(시간 정하기 설계 7절). 겹침과 같은 읽기(소유·함께하는
     * 일정, 회차 펼치기)와 같은 빼기(할 일·취소)를 쓴다. 회차마다 한 줄이고 이름은 겹침과 같이 그 회차의 이름이다. 기간 {@code [from, to)}와 조금이라도 겹치는 회차만 든다. 날마다 부르지 않고
     * 조회 한 번으로 돌려준다. 부른 사람 자신의 일정만 돌려준다.
     *
     * @param zone 사용자 시간대 — 반복 회차의 날을 여기서 센다(달력과 같다)
     */
    public List<BusyInterval> busyIntervals(UUID userId, OffsetDateTime from, OffsetDateTime to, ZoneId zone) {
        if (!to.isAfter(from)) {
            return List.of();
        }
        ConflictSpan range = new ConflictSpan(from, to);
        Collection<Schedule> mine = mineBetween(userId, from.minus(PAD), to.plus(PAD));
        if (mine.isEmpty()) {
            return List.of();
        }
        Mine expanded = Mine.of(
                mine,
                occurrences.overridesOf(userId, mine),
                zone,
                List.of(new ConflictSpan(from.minus(PAD), to.plus(PAD))));
        return expanded.sorted().stream()
                .filter(occurrence -> occurrence.span().overlaps(range))
                .map(occurrence -> new BusyInterval(
                        occurrence.occurrence().schedule().id(),
                        occurrence.occurrence().title(),
                        occurrence.span().start(),
                        occurrence.span().end(),
                        occurrence.occurrence().allDay()))
                .toList();
    }

    /** 다시 묻기를 기다리는 참여 줄은 물은 회차만(계열 전체를 물었으면 전부), 나머지는 전부. */
    private static List<LocalDate> onlyDatesOf(MyPlace place, Reconfirm reconfirm) {
        if (place != MyPlace.PARTICIPANT || reconfirm.series()) {
            return List.of();
        }
        return reconfirm.occurrenceDates();
    }

    /**
     * 확인할 회차들과 확인한 끝.
     *
     * @param onlyDates 비어 있지 않으면 그 원래 날짜의 회차만(지금 모습 — 옮겼으면 옮긴 시각, 지웠으면 없음)
     */
    private Probe probeOf(
            Schedule schedule, OccurrenceOverrides overrides, List<LocalDate> onlyDates, UUID excluded, ZoneId zone) {
        ScheduleOccurrences expanded = ScheduleOccurrences.of(schedule, zone, overrides);
        if (!onlyDates.isEmpty()) {
            List<Candidate> picked = onlyDates.stream()
                    .map(expanded::occurrenceOn)
                    .flatMap(Optional::stream)
                    .map(occurrence -> Candidate.of(occurrence, schedule.timezone()))
                    .sorted(Comparator.comparing(
                            candidate -> candidate.span().start().toInstant()))
                    .toList();
            return new Probe(picked, excluded, latestEnd(picked, now()));
        }
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            Candidate only = new Candidate(
                    schedule.startAt().atZoneSameInstant(zone).toLocalDate(),
                    ConflictSpan.of(schedule.startAt(), schedule.endAt(), schedule.allDay(), schedule.timezone()));
            return new Probe(List.of(only), excluded, only.span().end());
        }
        OffsetDateTime now = now();
        OffsetDateTime from = schedule.startAt().isAfter(now) ? schedule.startAt() : now;
        OffsetDateTime to = from.plusDays(maxRangeDays);
        List<Candidate> found = expanded.within(from, to).stream()
                .map(occurrence -> Candidate.of(occurrence, schedule.timezone()))
                .toList();
        boolean endsInside =
                schedule.recurrenceEndAt() != null && schedule.recurrenceEndAt().isBefore(to);
        return new Probe(found, excluded, endsInside ? latestEnd(found, from) : to);
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static OffsetDateTime latestEnd(List<Candidate> candidates, OffsetDateTime fallback) {
        return candidates.stream()
                .map(candidate -> candidate.span().end())
                .max(Comparator.comparing(OffsetDateTime::toInstant))
                .orElse(fallback);
    }

    /** 확인할 것들마다 겹치는 내 일정, 같은 차례로. 내 일정은 모두를 감싸는 기간으로 한 번 읽는다. */
    private List<List<ScheduleConflict>> match(UUID userId, ZoneId zone, List<Probe> probes) {
        List<ConflictSpan> spans = probes.stream()
                .flatMap(probe -> probe.candidates().stream())
                .map(Candidate::span)
                .sorted(Comparator.comparing(span -> span.start().toInstant()))
                .toList();
        if (spans.isEmpty()) {
            return probes.stream().map(probe -> List.<ScheduleConflict>of()).toList();
        }
        OffsetDateTime from = spans.getFirst().start().minus(PAD);
        OffsetDateTime to = spans.stream()
                .map(ConflictSpan::end)
                .max(Comparator.comparing(OffsetDateTime::toInstant))
                .orElseThrow()
                .plus(PAD);
        Collection<Schedule> mine = mineBetween(userId, from, to);
        if (mine.isEmpty()) {
            return probes.stream().map(probe -> List.<ScheduleConflict>of()).toList();
        }
        Mine expanded = Mine.of(mine, occurrences.overridesOf(userId, mine), zone, windowsOf(spans));
        return probes.stream().map(expanded::conflictsWith).toList();
    }

    /** 그 기간의 내 일정 — 달력 목록의 두 조회 그대로, 취소된 것과 할 일을 뺀다. */
    private Collection<Schedule> mineBetween(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        Map<UUID, Schedule> found = new LinkedHashMap<>();
        schedules.findOverlapping(userId, from, to).forEach(schedule -> found.put(schedule.id(), schedule));
        // 며칠째 기념일의 회차는 첫날에서 한참 뒤라 겹침으로는 걸리지 않는다(회차 조회와 같다).
        schedules
                .findCountingDaysStartedBefore(userId, to)
                .forEach(schedule -> found.putIfAbsent(schedule.id(), schedule));
        found.values().removeIf(schedule -> schedule.status() == ScheduleStatus.CANCELLED);
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> types = members.ownerCategoryTypesOf(found.keySet());
        found.values().removeIf(schedule -> TODO.equals(types.get(schedule.id())));
        return List.copyOf(found.values());
    }

    /**
     * 내 일정을 펼칠 기간들. 확인할 회차들을 시작 순으로 묶되 한 묶음은 상한 날 수 안이다 — 회차 펼치기는 날마다 짚어서 기간이 곧 비용이고,
     * 멀리 떨어진 두 줄(오늘과 반년 뒤)을 한 기간으로 펼치면 그 사이를 전부 짚는다.
     */
    private List<ConflictSpan> windowsOf(List<ConflictSpan> sortedSpans) {
        List<ConflictSpan> windows = new ArrayList<>();
        OffsetDateTime start = null;
        OffsetDateTime end = null;
        for (ConflictSpan span : sortedSpans) {
            if (start != null && span.start().isAfter(start.plusDays(maxRangeDays))) {
                windows.add(new ConflictSpan(start.minus(PAD), end.plus(PAD)));
                start = null;
            }
            if (start == null) {
                start = span.start();
                end = span.end();
            } else if (span.end().isAfter(end)) {
                end = span.end();
            }
        }
        windows.add(new ConflictSpan(start.minus(PAD), end.plus(PAD)));
        return windows;
    }

    /** 확인하는 시간의 회차 하나 — 그 회차가 시작하는 날(사용자 시간대)과 차지하는 시간. */
    private record Candidate(LocalDate at, ConflictSpan span) {

        static Candidate of(ScheduleOccurrence occurrence, ZoneId scheduleZone) {
            return new Candidate(
                    occurrence.date(),
                    ConflictSpan.of(occurrence.startAt(), occurrence.endAt(), occurrence.allDay(), scheduleZone));
        }
    }

    /** 확인할 것 하나 — 회차들(시작 순), 빼는 일정, 확인한 끝. */
    private record Probe(List<Candidate> candidates, UUID excluded, OffsetDateTime checkedUntil) {}

    private record OccurrenceKey(UUID scheduleId, LocalDate originalDate) {}

    private record MyOccurrence(ScheduleOccurrence occurrence, ConflictSpan span) {}

    /** 펼친 내 회차들, 시작 순. 회차 하나는 한 번만 든다(기간 둘에 걸쳐도). */
    private record Mine(List<MyOccurrence> sorted, Duration longest) {

        static Mine of(
                Collection<Schedule> schedules,
                Map<UUID, OccurrenceOverrides> overrides,
                ZoneId zone,
                List<ConflictSpan> windows) {
            Map<OccurrenceKey, MyOccurrence> found = new LinkedHashMap<>();
            for (Schedule schedule : schedules) {
                ScheduleOccurrences expanded = ScheduleOccurrences.of(
                        schedule, zone, overrides.getOrDefault(schedule.id(), OccurrenceOverrides.none()));
                for (ConflictSpan window : windows) {
                    for (ScheduleOccurrence occurrence : expanded.within(window.start(), window.end())) {
                        found.putIfAbsent(
                                new OccurrenceKey(schedule.id(), occurrence.originalDate()),
                                new MyOccurrence(
                                        occurrence,
                                        ConflictSpan.of(
                                                occurrence.startAt(),
                                                occurrence.endAt(),
                                                occurrence.allDay(),
                                                schedule.timezone())));
                    }
                }
            }
            List<MyOccurrence> sorted = found.values().stream()
                    .sorted(Comparator.comparing(
                            (MyOccurrence mine) -> mine.span().start().toInstant()))
                    .toList();
            Duration longest = sorted.stream()
                    .map(mine ->
                            Duration.between(mine.span().start(), mine.span().end()))
                    .max(Comparator.naturalOrder())
                    .orElse(Duration.ZERO);
            return new Mine(sorted, longest);
        }

        /** 시작 순으로 늘어놓았으니 회차마다 겹칠 수 있는 자리부터 끝이 지날 때까지만 본다. */
        List<ScheduleConflict> conflictsWith(Probe probe) {
            Map<OccurrenceKey, ScheduleConflict> hits = new LinkedHashMap<>();
            for (Candidate candidate : probe.candidates()) {
                Instant end = candidate.span().end().toInstant();
                for (int index = firstStartingFrom(
                                candidate.span().start().minus(longest).toInstant());
                        index < sorted.size()
                                && !sorted.get(index).span().start().toInstant().isAfter(end);
                        index++) {
                    MyOccurrence mine = sorted.get(index);
                    UUID scheduleId = mine.occurrence().schedule().id();
                    if (scheduleId.equals(probe.excluded()) || !mine.span().overlaps(candidate.span())) {
                        continue;
                    }
                    ScheduleOccurrence occurrence = mine.occurrence();
                    hits.putIfAbsent(
                            new OccurrenceKey(scheduleId, occurrence.originalDate()),
                            new ScheduleConflict(
                                    scheduleId,
                                    occurrence.title(),
                                    occurrence.startAt(),
                                    occurrence.endAt(),
                                    occurrence.allDay(),
                                    candidate.at(),
                                    mine.span().overlapMinutes(candidate.span())));
                }
            }
            return hits.values().stream().sorted(BY_START).toList();
        }

        private int firstStartingFrom(Instant from) {
            int low = 0;
            int high = sorted.size();
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (sorted.get(middle).span().start().toInstant().isBefore(from)) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            return low;
        }
    }
}
