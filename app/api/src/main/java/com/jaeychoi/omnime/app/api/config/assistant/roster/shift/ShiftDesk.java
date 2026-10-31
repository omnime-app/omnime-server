package com.jaeychoi.omnime.app.api.config.assistant.roster.shift;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ScheduledShift;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategory;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeRef;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;

/**
 * 근무 에이전트가 개인 근무·연장을 다루는 도구들의 공용 자리(개인 근무 서버 설계 8절, 연장 기획 5절). 근무 종류와 그 시간대, 그리고 "내 근무" — 내가
 * 주인인 살아 있는 일정 중 개인 근무({@link Schedule#personalShift})와 배정된 모임 근무({@link Schedule#isShift}) — 를 앱과 같은 저장소에서
 * 읽는다. 무엇이 내 근무인지·몇 분인지는 이 코드가 센다 — 모델이 고르거나 빼지 않는다.
 *
 * <p>모임 근무는 근무표가 만든 그 멤버 한 사람의 일정이라 일정 조회({@link ScheduleRepository#findOverlapping})가 그대로 돌려준다 — 숨긴 모임의
 * 일정은 조회가 거른다. 근무 이름·약칭·휴게 시간은 근무표 쪽({@link Rosters#shiftsOfSchedules})에서 읽는다. 근무표가 없어졌으면 그 근무는 빠진다.
 */
public final class ShiftDesk {
    /** 근무 하나에 남길 수 있는 연장 길이의 끝 — {@code ShiftOvertime.MAX_MINUTES}(12시간)와 같다. */
    static final int MAX_OVERTIME_MINUTES = 12 * 60;

    private final ShiftTypes shiftTypes;
    private final ScheduleRepository schedules;
    private final Rosters rosters;
    private final RosterDesk desk;

    public ShiftDesk(ShiftTypes shiftTypes, ScheduleRepository schedules, Rosters rosters, RosterDesk desk) {
        this.shiftTypes = shiftTypes;
        this.schedules = schedules;
        this.rosters = rosters;
        this.desk = desk;
    }

    /**
     * 내 근무 하나.
     *
     * @param teamId 모임 근무면 그 모임, 개인 근무면 비어 있다
     * @param group 개인 근무면 근무 종류 이름(내가 지은 것), 모임 근무면 모임 이름
     * @param date 근무 날 — 개인 근무는 넣을 때 정한 날, 모임 근무는 근무표의 날
     * @param breakMinutes 휴게 시간 — 개인 근무는 지금 그 근무 시간대의 값(시간대를 지웠으면 0), 모임 근무는 근무표의 근무 규칙 값
     */
    public record MyShift(
            Schedule schedule,
            UUID teamId,
            UUID categoryId,
            String group,
            String code,
            String name,
            LocalDate date,
            int breakMinutes) {

        public boolean team() {
            return teamId != null;
        }

        public UUID id() {
            return schedule.id();
        }

        public Instant start() {
            return schedule.startAt().toInstant();
        }

        public Instant end() {
            return schedule.endAt() == null ? start() : schedule.endAt().toInstant();
        }

        public ZoneId zone() {
            return schedule.timezone();
        }

        /** 시작부터 끝까지(휴게 포함, 분). 이날만 바꾼 시각도 그대로 센다. */
        public int lengthMinutes() {
            return (int) java.time.Duration.between(start(), end()).toMinutes();
        }

        /** 근무 시간 — 길이에서 휴게를 뺀다(연장 기획 Q5). */
        public int workedMinutes() {
            return Math.max(0, lengthMinutes() - breakMinutes);
        }

        /** "데이(D)" — 모임 근무는 근무표의 근무 이름("오픈"). */
        public String shiftLabel() {
            return team() ? name : name + "(" + code + ")";
        }

        /** "‘카페팀’ 오픈" · "‘근무’ 데이(D)" — 모델과 고르기 카드에 보이는 한 줄. 이름은 따옴표 안의 자료다. */
        public String label() {
            return RosterDesk.quoted(group) + " " + shiftLabel();
        }

        /** "07:00~15:00" — 근무의 시간대로. */
        public String hours() {
            return ShiftWords.clock(start(), zone()) + "~" + ShiftWords.clock(end(), zone());
        }
    }

    // ---- 근무 종류 ----

    /** 내 근무 종류와 그 시간대, 이름 차례. 성격이 근무인 것만. */
    public List<ShiftCategory> categories(UUID userId) {
        return shiftTypes.shiftCategoryIds(userId).stream()
                .map(id -> shiftTypes.shiftCategory(userId, id))
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing(ShiftCategory::name).thenComparing(ShiftCategory::id))
                .toList();
    }

    public Optional<ShiftCategory> category(UUID userId, UUID categoryId) {
        return shiftTypes.shiftCategory(userId, categoryId);
    }

    // ---- 내 근무 ----

    /** {@code [from, to)}에 걸친 내 근무, 시작 차례. 반복 일정·종일 일정은 근무가 아니다. */
    public List<MyShift> shiftsBetween(UUID userId, Instant from, Instant to) {
        List<Schedule> found = schedules
                .findOverlapping(
                        userId,
                        OffsetDateTime.ofInstant(from, ZoneOffset.UTC),
                        OffsetDateTime.ofInstant(to, ZoneOffset.UTC))
                .stream()
                .filter(schedule -> schedule.personalShift() != null || schedule.isShift())
                .filter(schedule -> !schedule.allDay() && schedule.recurrence() == ScheduleRecurrence.NONE)
                .filter(schedule -> schedule.startAt().toInstant().isBefore(to)
                        && endOf(schedule).isAfter(from))
                .toList();
        if (found.isEmpty()) {
            return List.of();
        }
        List<UUID> teamShiftIds =
                found.stream().filter(Schedule::isShift).map(Schedule::id).toList();
        Map<UUID, ScheduledShift> teamShifts =
                teamShiftIds.isEmpty() ? Map.of() : rosters.shiftsOfSchedules(teamShiftIds);
        Map<UUID, String> teamNames = teamShiftIds.isEmpty()
                ? Map.of()
                : desk.teamsOf(userId).stream()
                        .collect(Collectors.toMap(RosterDesk.TeamLabel::id, RosterDesk.TeamLabel::name, (a, b) -> a));
        Map<UUID, Optional<ShiftCategory>> categories = new HashMap<>();
        List<MyShift> mine = new ArrayList<>();
        for (Schedule schedule : found) {
            if (schedule.isShift()) {
                ScheduledShift team = teamShifts.get(schedule.id());
                if (team == null || !teamNames.containsKey(team.teamId())) {
                    continue;
                }
                mine.add(new MyShift(
                        schedule,
                        team.teamId(),
                        null,
                        teamNames.get(team.teamId()),
                        team.shift().code(),
                        team.shift().name(),
                        team.date(),
                        team.shift().breakMinutes()));
                continue;
            }
            PersonalShift personal = schedule.personalShift();
            Optional<ShiftCategory> category = schedule.categoryId() == null
                    ? Optional.empty()
                    : categories.computeIfAbsent(schedule.categoryId(), id -> shiftTypes.shiftCategory(userId, id));
            int breakMinutes = category.flatMap(found2 ->
                            personal.typeId() == null ? Optional.<ShiftTypeRef>empty() : found2.type(personal.typeId()))
                    .map(ShiftTypeRef::breakMinutes)
                    .orElse(0);
            mine.add(new MyShift(
                    schedule,
                    null,
                    category.map(ShiftCategory::id).orElse(null),
                    category.map(ShiftCategory::name).orElse(schedule.title()),
                    personal.code(),
                    personal.name() == null ? personal.code() : personal.name(),
                    personal.date() != null
                            ? personal.date()
                            : schedule.startAt()
                                    .atZoneSameInstant(schedule.timezone())
                                    .toLocalDate(),
                    breakMinutes));
        }
        mine.sort(Comparator.comparing(MyShift::start).thenComparing(MyShift::code));
        return mine;
    }

    /** 그날 시작한 내 근무 — 근무 날로 센다(나이트는 시작한 날의 근무다). */
    public List<MyShift> shiftsOn(UUID userId, LocalDate day, ZoneId zone) {
        Instant from = day.minusDays(1).atStartOfDay(zone).toInstant();
        Instant to = day.plusDays(2).atStartOfDay(zone).toInstant();
        return shiftsBetween(userId, from, to).stream()
                .filter(shift -> shift.date().equals(day))
                .toList();
    }

    /** 그 일정이 지금 내 근무이면 그것. */
    public Optional<MyShift> shift(UUID userId, UUID scheduleId) {
        Optional<Schedule> schedule = schedules.findByIdAndUserId(scheduleId, userId);
        if (schedule.isEmpty() || schedule.get().startAt() == null) {
            return Optional.empty();
        }
        Instant start = schedule.get().startAt().toInstant();
        return shiftsBetween(userId, start, start.plusSeconds(1)).stream()
                .filter(shift -> shift.id().equals(scheduleId))
                .findFirst();
    }

    // ---- 카드 ----

    public RosterDesk roster() {
        return desk;
    }

    /** 카드를 누르면 열 앱 화면 — 근무 카드와 같은 꼴 {@code {screen, …id}}. */
    ObjectNode screen(String screen) {
        return desk.json().createObjectNode().put("screen", screen);
    }

    /** 이 사람이 그 근무 종류를 말했나 — 근무 종류가 둘 이상일 때 모델이 고른 것인지 가른다. */
    static boolean named(String turnText, String name) {
        return name != null
                && !name.isBlank()
                && turnText.replaceAll("\\s+", "").contains(name.replaceAll("\\s+", ""));
    }

    private static Instant endOf(Schedule schedule) {
        return schedule.endAt() == null
                ? schedule.startAt().toInstant()
                : schedule.endAt().toInstant();
    }
}
