package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.jaeychoi.omnime.app.api.config.CreateItinerary;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup.Provenance;
import com.jaeychoi.omnime.app.api.controller.spec.ScheduleApiSpec;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.schedule.course.AddCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ChangeCourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.course.DeleteCourseStop;
import com.jaeychoi.omnime.domain.schedule.course.ListCourseStops;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarEdit;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.OverdueSchedules;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCompletionLog;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.PairRequest;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.LastEdit;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.SharingBadge;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckOccurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherChallenges;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherView;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepProgress;
import com.jaeychoi.omnime.domain.schedule.step.SetScheduleStepDone;
import com.jaeychoi.omnime.domain.schedule.team.Reconfirm;
import com.jaeychoi.omnime.domain.schedule.team.ShiftBadge;
import com.jaeychoi.omnime.domain.schedule.team.ShiftSwap;
import com.jaeychoi.omnime.domain.schedule.team.TeamBadge;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleBadges;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.ListOverdueSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedulesInRange;
import com.jaeychoi.omnime.domain.schedule.usecase.PairExternalCalendars;
import com.jaeychoi.omnime.domain.schedule.usecase.SearchSchedules;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/schedules")
public class ScheduleController implements ScheduleApiSpec {

    /** 상세에 싣는 함께하는 챌린지 기록의 날수. 매주 챌린지의 최근 14회차까지 덮는다. */
    private static final int TOGETHER_RECENT_DAYS = 100;

    /**
     * 응답의 {@code status}. 일정에는 상태 칸이 없다(재설계 PR-E — CANCELLED를 적는 코드가 없었다). 앱이 읽는 모양을 바꾸지 않으려고 늘 이 값을
     * 싣는다.
     */
    static final String ACTIVE_STATUS = "ACTIVE";

    private final CreateSchedule createSchedule;
    private final CreateSchedules createSchedules;
    private final PairExternalCalendars pairExternalCalendars;
    private final ListSchedules listSchedules;
    private final ListSchedulesInRange listSchedulesInRange;
    private final SearchSchedules searchSchedules;
    /** 앱의 상세·수정·삭제는 공유를 아는 앞문을 지난다. AI가 고치는 길은 기존 유스케이스를 소유자로 그대로 부른다. */
    private final ResolveScheduleAccess scheduleAccess;

    private final ViewSchedule viewSchedule;
    private final UpdateSharedSchedule updateSharedSchedule;
    private final DeleteOrLeaveSchedule deleteOrLeaveSchedule;
    private final EditSharedSchedule editSharedSchedule;
    /** 체크·풀기. 함께하는 챌린지면 누른 사람의 체크이고 모두 해냈을 때만 완료다. */
    private final CheckOccurrence checkOccurrence;

    private final TogetherChallenges together;
    private final ListScheduleCompletions completions;
    private final ReplaceScheduleSteps replaceSteps;
    private final SetScheduleStepDone setStepDone;
    private final ListScheduleSteps steps;
    private final ListOverdueSchedules overdueSchedules;
    /** 여정의 코스. 여정 종류(소유자의 것)일 때만 응답에 싣는다 — {@link #showsCourse}. */
    private final ListCourseStops courseStops;

    private final AddCourseStops addCourseStops;
    private final ChangeCourseStop changeCourseStop;
    private final DeleteCourseStop deleteCourseStop;
    private final CreateItinerary createItinerary;
    private final ItineraryCategories itineraries;
    /** 개인 근무 표시({@code shift}). 근무 종류(소유자의 것)일 때만 싣는다 — {@link #showsShift}. */
    private final ShiftTypes shiftTypes;
    /** 근무의 연장({@code shift.overtime}·{@code team.shift.overtime}). 보는 사람 자신의 것만 싣는다. */
    private final ShiftOvertimes shiftOvertimes;

    private final InterpretationProvenanceLookup provenance;
    private final ListScheduleOccurrences listScheduleOccurrences;
    private final GetUserProfile getUserProfile;
    /**
     * 메모 길이. 사용자가 적은 메모는 소유자의 요금제로 막고, 캘린더 동기화({@code fromCalendarSync})로 들어온 메모는 받는다.
     */
    private final ScheduleNotes scheduleNotes;

    /** 모임 일정의 모임 표시({@code team}). 목록 하나에 조회가 많아야 셋이다. */
    private final TeamScheduleBadges teamBadges;

    /** 마지막 수정 줄의 프로필 사진. */
    private final PeoplePhotos photos;

    private final Clock clock;
    private final VisibleTextGuard guard;
    private final BlockLenses lenses;

    @Override
    @PostMapping
    public ResponseEntity<ScheduleResponse> create(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody CreateScheduleRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<CourseStopDraft> courseDrafts = request.courseStopDrafts();
        NewSchedule input = request.toNewSchedule(
                scheduleNotes.accepted(userId, request.description(), request.fromCalendarSync()));
        // 코스를 함께 적었으면 일정과 한 트랜잭션이다 — 코스가 기간 밖이면 일정도 만들지 않는다.
        Schedule schedule = courseDrafts.isEmpty()
                ? createSchedule.create(userId, input)
                : createItinerary.create(userId, input, courseDrafts);
        return ResponseEntity.status(HttpStatus.CREATED).body(responseFor(userId, schedule));
    }

    @Override
    @GetMapping
    public ScheduleCursorPageResponse list(
            @AuthenticationPrincipal Jwt accessToken,
            @RequestParam(required = false) OffsetDateTime from,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        CursorPage<Schedule> page = listSchedules.list(userId, from, cursor, limit);
        Map<UUID, SharingBadge> badges = viewSchedule.badgesOf(userId, page.content());
        Map<UUID, TeamBadge> teams = teamBadges.badgesOf(userId, page.content());
        return ScheduleCursorPageResponse.from(
                page,
                listScheduleOccurrences.overridesOf(userId, page.content()),
                badges,
                togetherAround(userId, page.content()),
                coursesOf(userId, page.content(), badges, teams),
                teams,
                shiftsOf(userId, page.content(), badges, teams));
    }

    /**
     * 완료 기록을 <b>이 응답에 함께 싣는다.</b> 달력 한 화면이 서른 건인데 체크를 따로 물으면 요청이
     * 서른 번 는다. 구간 조회에 얹으면 0번이다.
     *
     * <p>구간에 걸친 회차만 준다. 이 화면이 그리는 것이 그 구간이다. 기간 안으로 옮겨 온 회차는 완료 기록의 키가 원래
     * 날짜라 그 날짜의 기록도 함께 싣는다.
     *
     * <p>반복 계열에는 <b>회차 예외 전부</b>({@code occurrenceOverrides})를 기간과 상관없이 싣는다. 새 앱은 이것으로 펼치고,
     * 동기화 해시의 재료가 상세와 같아야 해서 기간으로 자르지 않는다(계열 하나에 500개가 상한이다). 옛 앱은 모르는 칸을
     * 무시한다. 옮긴 회차가 기간과 겹치는 계열은 계열의 칸이 기간 밖이어도 여기 든다.
     */
    @Override
    @GetMapping("/range")
    public List<ScheduleSummaryResponse> range(
            @AuthenticationPrincipal Jwt accessToken,
            @RequestParam OffsetDateTime from,
            @RequestParam OffsetDateTime to) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<Schedule> schedules = listSchedulesInRange.list(userId, from, to);
        List<UUID> ids = schedules.stream().map(Schedule::id).toList();
        Map<UUID, OccurrenceOverrides> overrides = listScheduleOccurrences.overridesOf(userId, schedules);
        Map<UUID, Set<LocalDate>> movedIn = movedInto(overrides, from, to);
        Map<UUID, List<LocalDate>> done = completedIn(ids, from.toLocalDate(), to.toLocalDate(), movedIn);
        Map<UUID, ScheduleStepProgress> progress = currentProgress(userId, schedules);
        Map<UUID, SharingBadge> badges = viewSchedule.badgesOf(userId, schedules);
        Map<UUID, TeamBadge> teams = teamBadges.badgesOf(userId, schedules);
        Map<UUID, List<CourseStopResponse>> courses = coursesOf(userId, schedules, badges, teams);
        Map<UUID, PersonalShiftResponse> shifts = shiftsOf(userId, schedules, badges, teams);
        Map<UUID, TogetherView> togetherViews = together.viewsOf(
                schedules,
                userId,
                from.toLocalDate().minusDays(1),
                to.toLocalDate().plusDays(1));
        return schedules.stream()
                .map(schedule -> {
                    HiddenFields hidden = hiddenOf(badges, schedule.id());
                    return ScheduleSummaryResponse.from(
                                    schedule,
                                    done.getOrDefault(schedule.id(), List.of()),
                                    hidden.applyTo(progress.getOrDefault(schedule.id(), ScheduleStepProgress.none())),
                                    hidden.applyTo(overrides.getOrDefault(schedule.id(), OccurrenceOverrides.none())))
                            .withSharing(SharingSummaryResponse.of(
                                    badges.get(schedule.id()), togetherViews.get(schedule.id())))
                            .withCourseStops(courses.getOrDefault(schedule.id(), List.of()))
                            .withTeam(ScheduleTeamResponse.of(teams.get(schedule.id())))
                            .withShift(shifts.get(schedule.id()));
                })
                .toList();
    }

    /**
     * 기간 안에 <b>실제로 있는 회차</b>를 회차마다 한 줄씩. "이번 주에 무슨 일정이 있어?"에 답하는 조회다 —
     * {@code /range}는 달력이 스스로 펼치도록 계열 행을 한 번씩 주므로, 월요일에만 도는 회의가 수요일 하루짜리 기간에도
     * 걸린다. 이쪽은 그 기간에 회차가 있는 것만 준다.
     *
     * <p>날은 사용자 프로필의 시간대에서 센다. 완료 기록과 하위 작업 진행은 {@code /range}와 같이 싣는다.
     *
     * <p><b>회차 예외는 계열마다 이 응답의 첫 줄에만 싣는다</b>({@code occurrenceOverrides}). 같은 계열의 다음 줄들은 이 칸이
     * {@code null}이다 — 앞 줄의 것을 쓰라는 뜻이고, 빈 배열({@code []}, 예외 없음)과 다르다. 예전에는 회차 줄마다 계열의 예외
     * 전부를 되풀이해 실어 응답의 절반 이상이 그것이었다(예외 40개짜리 매주 계열이면 한 달 12줄 × 40개). 배열 모양은 그대로라
     * 이 칸을 읽지 않는 옛 앱(1.7.x)은 영향이 없다.
     *
     * <p><b>회차 예외를 따른다.</b> 지운 회차는 줄이 없고, 옮긴 회차는 새 시각이다({@code occurrenceStartAt}만 읽는 옛
     * 앱에도 맞게 보인다). {@code originalDate}가 완료·체크·편집의 키다.
     */
    @Override
    @GetMapping("/occurrences")
    public List<ScheduleOccurrenceResponse> occurrences(
            @AuthenticationPrincipal Jwt accessToken,
            @RequestParam OffsetDateTime from,
            @RequestParam OffsetDateTime to) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<ScheduleOccurrence> found = listScheduleOccurrences.list(userId, from, to, zoneOf(userId));
        Map<UUID, Schedule> series = new LinkedHashMap<>();
        found.forEach(occurrence -> series.putIfAbsent(occurrence.schedule().id(), occurrence.schedule()));
        List<UUID> ids = List.copyOf(series.keySet());
        Map<UUID, OccurrenceOverrides> overrides = listScheduleOccurrences.overridesOf(userId, series.values());
        Map<UUID, Set<LocalDate>> movedIn = new HashMap<>();
        found.stream().filter(ScheduleOccurrence::moved).forEach(occurrence -> movedIn.computeIfAbsent(
                        occurrence.schedule().id(), key -> new HashSet<>())
                .add(occurrence.originalDate()));
        Map<UUID, List<LocalDate>> done = completedIn(ids, from.toLocalDate(), to.toLocalDate(), movedIn);
        Map<UUID, ScheduleStepProgress> progress = steps.progress(ids);
        Map<UUID, Set<LocalDate>> recurringKeys = new HashMap<>();
        found.stream()
                .filter(occurrence -> occurrence.schedule().recurrence() != ScheduleRecurrence.NONE)
                .filter(occurrence ->
                        progress.getOrDefault(occurrence.schedule().id(), ScheduleStepProgress.none())
                                        .total()
                                > 0)
                .forEach(occurrence -> recurringKeys
                        .computeIfAbsent(occurrence.schedule().id(), key -> new HashSet<>())
                        .add(occurrence.originalDate()));
        Map<UUID, Map<LocalDate, Integer>> doneOn = steps.doneOn(recurringKeys);
        Map<UUID, SharingBadge> badges = viewSchedule.badgesOf(userId, series.values());
        Map<UUID, TeamBadge> teams = teamBadges.badgesOf(userId, series.values());
        Map<UUID, List<CourseStopResponse>> courses = coursesOf(userId, series.values(), badges, teams);
        Map<UUID, PersonalShiftResponse> shifts = shiftsOf(userId, series.values(), badges, teams);
        Map<UUID, TogetherView> togetherViews = together.viewsOf(
                series.values(),
                userId,
                from.toLocalDate().minusDays(1),
                to.toLocalDate().plusDays(1));
        Set<UUID> carried = new HashSet<>();
        return found.stream()
                .map(occurrence -> {
                    UUID scheduleId = occurrence.schedule().id();
                    HiddenFields hidden = hiddenOf(badges, scheduleId);
                    return ScheduleOccurrenceResponse.from(
                            hidden.applyTo(occurrence),
                            done.getOrDefault(scheduleId, List.of()),
                            hidden.applyTo(progressOf(occurrence, progress, doneOn)),
                            carried.add(scheduleId)
                                    ? hidden.applyTo(overrides.getOrDefault(scheduleId, OccurrenceOverrides.none()))
                                    : null,
                            SharingSummaryResponse.of(badges.get(scheduleId), togetherViews.get(scheduleId)),
                            courses.getOrDefault(scheduleId, List.of()),
                            ScheduleTeamResponse.of(teams.get(scheduleId)),
                            shifts.get(scheduleId));
                })
                .toList();
    }

    /**
     * 회차 한 줄의 하위 작업 진행. 반복 계열은 그 회차(원래 날짜)의 체크를 센다 — 목록은 계열이 함께 쓰고 체크는 회차마다다.
     */
    private static ScheduleStepProgress progressOf(
            ScheduleOccurrence occurrence,
            Map<UUID, ScheduleStepProgress> progress,
            Map<UUID, Map<LocalDate, Integer>> doneOn) {
        ScheduleStepProgress series =
                progress.getOrDefault(occurrence.schedule().id(), ScheduleStepProgress.none());
        if (occurrence.schedule().recurrence() == ScheduleRecurrence.NONE || series.total() == 0) {
            return series;
        }
        return new ScheduleStepProgress(
                series.total(),
                doneOn.getOrDefault(occurrence.schedule().id(), Map.of()).getOrDefault(occurrence.originalDate(), 0));
    }

    /**
     * 계열 행마다의 하위 작업 진행. 반복 계열은 "지금 회차"(오늘을 포함해 그 뒤로 시작하는 첫 회차)의 체크를 센다 — 날짜를
     * 모르는 목록이 그릴 회차는 그것이다. 하위 작업이 있는 반복 계열이 있을 때만 사용자 시간대를 읽는다.
     */
    private Map<UUID, ScheduleStepProgress> currentProgress(UUID userId, List<Schedule> schedules) {
        Map<UUID, ScheduleStepProgress> progress =
                steps.progress(schedules.stream().map(Schedule::id).toList());
        List<Schedule> recurringWithSteps = schedules.stream()
                .filter(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE)
                .filter(schedule -> progress.getOrDefault(schedule.id(), ScheduleStepProgress.none())
                                .total()
                        > 0)
                .toList();
        if (recurringWithSteps.isEmpty()) {
            return progress;
        }
        ZoneId zone = zoneOf(userId);
        LocalDate today = LocalDate.now(clock.withZone(zone));
        Map<UUID, LocalDate> keys = new HashMap<>();
        recurringWithSteps.forEach(
                schedule -> keys.put(schedule.id(), listScheduleOccurrences.currentKey(schedule, zone, today)));
        Map<UUID, Set<LocalDate>> asked = new HashMap<>();
        keys.forEach((scheduleId, key) -> asked.put(scheduleId, Set.of(key)));
        Map<UUID, Map<LocalDate, Integer>> doneOn = steps.doneOn(asked);
        Map<UUID, ScheduleStepProgress> adjusted = new HashMap<>(progress);
        keys.forEach((scheduleId, key) -> adjusted.put(
                scheduleId,
                new ScheduleStepProgress(
                        progress.get(scheduleId).total(),
                        doneOn.getOrDefault(scheduleId, Map.of()).getOrDefault(key, 0))));
        return adjusted;
    }

    /** 기간과 겹치는 옮긴 회차들의 원래 날짜, 계열별. */
    private static Map<UUID, Set<LocalDate>> movedInto(
            Map<UUID, OccurrenceOverrides> overrides, OffsetDateTime from, OffsetDateTime to) {
        Map<UUID, Set<LocalDate>> movedIn = new HashMap<>();
        overrides.forEach((scheduleId, list) -> list.moved().stream()
                .filter(moved -> moved.startAt().isBefore(to)
                        && (!moved.startAt().isBefore(from)
                                || (moved.endAt() != null && moved.endAt().isAfter(from))))
                .forEach(moved -> movedIn.computeIfAbsent(scheduleId, key -> new HashSet<>())
                        .add(moved.date())));
        return movedIn;
    }

    /**
     * 기간의 완료 날짜에 기간 안으로 옮겨 온 회차의 원래 날짜를 더한다. 원래 날짜가 기간 밖일 수 있어 읽는 창을 넓히되,
     * 돌려주는 것은 기간의 날짜와 그 원래 날짜들뿐이다 — 넓힌 창의 다른 날까지 실으면 옛 앱의 연속 기록 계산이 흔들린다.
     */
    private Map<UUID, List<LocalDate>> completedIn(
            List<UUID> ids, LocalDate from, LocalDate to, Map<UUID, Set<LocalDate>> movedIn) {
        LocalDate readFrom = from;
        LocalDate readTo = to;
        for (Set<LocalDate> dates : movedIn.values()) {
            for (LocalDate date : dates) {
                readFrom = date.isBefore(readFrom) ? date : readFrom;
                readTo = date.isAfter(readTo) ? date : readTo;
            }
        }
        Map<UUID, List<LocalDate>> read = completions.inRange(ids, readFrom, readTo);
        if (movedIn.isEmpty()) {
            return read;
        }
        Map<UUID, List<LocalDate>> kept = new HashMap<>();
        read.forEach((scheduleId, dates) -> kept.put(
                scheduleId,
                dates.stream()
                        .filter(date -> (!date.isBefore(from) && !date.isAfter(to))
                                || movedIn.getOrDefault(scheduleId, Set.of()).contains(date))
                        .toList()));
        return kept;
    }

    /** 목록 한 화면의 함께하는 챌린지 — 오늘 앞뒤 하루. 목록 줄의 "3/5"가 읽는다. */
    private Map<UUID, TogetherView> togetherAround(UUID userId, Collection<Schedule> listed) {
        LocalDate today = LocalDate.now(clock.withZone(zoneOf(userId)));
        return together.viewsOf(listed, userId, today.minusDays(1), today.plusDays(1));
    }

    /** 상세의 함께하는 챌린지 — 최근 기록 점이 읽는 구간(앱은 최근 14회차를 그린다)을 넉넉히. */
    private TogetherView togetherRecent(UUID userId, Schedule schedule) {
        LocalDate today = LocalDate.now(clock.withZone(zoneOf(userId)));
        return together.viewsOf(List.of(schedule), userId, today.minusDays(TOGETHER_RECENT_DAYS), today.plusDays(1))
                .get(schedule.id());
    }

    /** 사용자 프로필의 시간대. 회차의 날과 회차 예외의 키가 이 자로 센다. */
    private ZoneId zoneOf(UUID userId) {
        return getUserProfile.byId(userId).user().timezone();
    }

    /**
     * 마감이 지났는데 아직 체크하지 않은 일정. 예정 탭과 오늘 칸이 <b>맨 위 한 묶음</b>으로 그린다.
     *
     * <p>이것은 <b>조회 구간 밖</b>에 있다 — 9월 10일 마감이 9월 18일 화면에 떠야 하는데, 예정 탭이 묻는
     * 구간은 오늘부터다. 그래서 따로 묻는 길이 있다.
     *
     * <p>{@code asOf}는 <b>사용자 시간대의 오늘 0시</b>다. 서버 시계로 정하면 시간대를 바꾼 사람에게
     * 하루 어긋나고, <b>오늘 마감은 아직 밀린 것이 아니다.</b>
     */
    @Override
    @GetMapping("/overdue")
    public OverdueScheduleResponse overdue(
            @AuthenticationPrincipal Jwt accessToken, @RequestParam OffsetDateTime asOf) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        OverdueSchedules overdue = overdueSchedules.list(userId, asOf);
        Map<UUID, ScheduleStepProgress> progress =
                steps.progress(overdue.schedules().stream().map(Schedule::id).toList());
        Map<UUID, SharingBadge> badges = viewSchedule.badgesOf(userId, overdue.schedules());
        Map<UUID, TogetherView> togetherViews = togetherAround(userId, overdue.schedules());
        Map<UUID, TeamBadge> teams = teamBadges.badgesOf(userId, overdue.schedules());
        Map<UUID, PersonalShiftResponse> shifts = shiftsOf(userId, overdue.schedules(), badges, teams);
        return new OverdueScheduleResponse(
                overdue.schedules().stream()
                        .map(schedule -> ScheduleSummaryResponse.from(
                                        schedule,
                                        List.of(),
                                        hiddenOf(badges, schedule.id())
                                                .applyTo(progress.getOrDefault(
                                                        schedule.id(), ScheduleStepProgress.none())),
                                        OccurrenceOverrides.none())
                                .withSharing(SharingSummaryResponse.of(
                                        badges.get(schedule.id()), togetherViews.get(schedule.id())))
                                .withTeam(ScheduleTeamResponse.of(teams.get(schedule.id())))
                                .withShift(shifts.get(schedule.id())))
                        .toList(),
                overdue.total());
    }

    /**
     * 그 회차를 해냈다고 적는다. <b>이미 적혀 있어도 성공이다</b> — 체크는 손가락이 두 번 닿기 쉬운
     * 자리이고, 두 번째가 실패로 떨어지면 앱이 "문제가 생겼어요"를 띄우는데 실제로는 원하던 상태다.
     *
     * <p>날짜는 <b>앱이 정한다.</b> 어느 날인지는 사용자 시간대의 것이라 서버 시계로 자르면 하루 어긋난다. 키는 회차의
     * <b>원래 날짜</b>다 — 옮긴 회차를 옮긴 날짜로 보내는 옛 앱의 체크는 원래 날짜로 맞춰 적는다.
     */
    @Override
    @PutMapping("/{id}/completions/{date}")
    public ResponseEntity<Void> complete(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ZoneId zone = zoneOf(userId);
        editSharedSchedule.check(userId, id, ownerId -> checkOccurrence.check(ownerId, id, date, zone, userId));
        return ResponseEntity.noContent().build();
    }

    /**
     * 단계 목록을 <b>통째로</b> 바꾼다. 순서 바꾸기·지우기·더하기가 한 번에 일어나는 화면이라
     * 낱개 연산으로 나누면 중간 상태가 화면과 표 양쪽에 생긴다.
     *
     * <p><b>순서는 받은 차례다.</b> 보낸 {@code sortOrder}를 믿으면 빠진 번호와 겹친 번호가 그대로
     * 들어온다 — 화면이 보여준 차례가 사용자가 정한 것이다.
     */
    @Override
    @PutMapping("/{id}/steps")
    public List<ScheduleStepResponse> putSteps(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody ReplaceStepsRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        return editSharedSchedule
                .editSteps(userId, id, ownerId -> replaceSteps.replace(ownerId, id, request.titles()))
                .stream()
                .map(ScheduleStepResponse::from)
                .toList();
    }

    /**
     * 여정에 코스를 더한다 — 입력 줄 한 곳도, 붙여넣은 여러 곳도. <b>전부 넣거나 하나도 넣지 않는다.</b> 응답은 정렬된 전체
     * 목록이라 앱이 새 줄의 자리를 따로 셈하지 않는다.
     */
    @Override
    @PostMapping("/{id}/course-stops")
    public ResponseEntity<List<CourseStopResponse>> addCourseStops(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody AddCourseStopsRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<CourseStopDraft> drafts =
                request.stops().stream().map(CourseStopRequest::toDraft).toList();
        List<CourseStop> stops =
                editSharedSchedule.edit(userId, id, ownerId -> addCourseStops.add(ownerId, id, drafts));
        return ResponseEntity.status(HttpStatus.CREATED).body(CourseStopResponse.listOf(stops));
    }

    /** 코스 한 줄을 통째로 바꾼다. 시각을 비우면 그날의 "시간 미정"으로 간다. */
    @Override
    @PutMapping("/{id}/course-stops/{stopId}")
    public List<CourseStopResponse> changeCourseStop(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable UUID stopId,
            @Valid @RequestBody CourseStopRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        return CourseStopResponse.listOf(editSharedSchedule.edit(
                userId, id, ownerId -> changeCourseStop.change(ownerId, id, stopId, request.toDraft())));
    }

    @Override
    @DeleteMapping("/{id}/course-stops/{stopId}")
    public ResponseEntity<Void> deleteCourseStop(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @PathVariable UUID stopId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        editSharedSchedule.run(userId, id, ownerId -> deleteCourseStop.delete(ownerId, id, stopId));
        return ResponseEntity.noContent().build();
    }

    /**
     * 단계 하나를 체크하거나 되돌린다.
     *
     * <p><b>단계를 다 해도 위를 저절로 완료하지 않는다.</b> 다섯 단계를 다 했어도 "보냈다"는 사람이
     * 판단한다. 저절로 닫으면 되돌리는 길을 또 만들어야 한다.
     *
     * <p>반복 일정은 회차마다 체크가 따로다. {@code occurrenceDate}(회차의 원래 날짜)가 없으면(옛 앱) "지금 회차"다.
     */
    @Override
    @PatchMapping("/{id}/steps/{stepId}")
    public ResponseEntity<Void> patchStep(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable UUID stepId,
            @Valid @RequestBody StepDoneRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ZoneId zone = zoneOf(userId);
        editSharedSchedule.checkStep(
                userId,
                id,
                ownerId -> setStepDone.set(ownerId, id, stepId, request.done(), request.occurrenceDate(), zone));
        return ResponseEntity.noContent().build();
    }

    /** 체크를 되돌린다. 없던 것을 지워도 성공이다. */
    @Override
    @DeleteMapping("/{id}/completions/{date}")
    public ResponseEntity<Void> uncomplete(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ZoneId zone = zoneOf(userId);
        editSharedSchedule.check(userId, id, ownerId -> checkOccurrence.uncheck(ownerId, id, date, zone, userId));
        return ResponseEntity.noContent().build();
    }

    @Override
    @GetMapping("/search")
    public ScheduleCursorPageResponse search(
            @AuthenticationPrincipal Jwt accessToken,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) SchedulePeriod period,
            @RequestParam(defaultValue = "false") boolean shared,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit) {
        ScheduleSearchCriteria criteria = new ScheduleSearchCriteria(q, categoryId, period, shared);
        UUID userId = AuthenticatedUserId.of(accessToken);
        CursorPage<Schedule> page = searchSchedules.search(userId, criteria, cursor, limit);
        Map<UUID, SharingBadge> badges = viewSchedule.badgesOf(userId, page.content());
        Map<UUID, TeamBadge> teams = teamBadges.badgesOf(userId, page.content());
        return ScheduleCursorPageResponse.from(
                page,
                listScheduleOccurrences.overridesOf(userId, page.content()),
                badges,
                togetherAround(userId, page.content()),
                coursesOf(userId, page.content(), badges, teams),
                teams,
                shiftsOf(userId, page.content(), badges, teams));
    }

    /**
     * 여러 개를 한 번에 만든다. 형식·메모가 틀린 항목은 여기서 그 자리만 거절하고, 남은 것은 {@link CreateSchedules}가 확인한 뒤
     * 트랜잭션 하나에 묶어 넣는다 — 하나가 거절돼도 나머지는 남는다. 같은 외부 캘린더 짝으로 이미 있으면 그것을 돌려주므로, 응답을
     * 못 받고 다시 보내도 두 벌이 되지 않는다. 코스를 함께 적은 항목은 코스와 한 몸이어야 해서 한 건 만들기로 따로 만든다.
     *
     * <p>응답은 커밋 뒤에 만든다 — 한 줄마다 조회가 여럿 붙는데, 쓰기 트랜잭션을 그만큼 붙잡을 까닭이 없다.
     */
    @Override
    @PostMapping("/batch")
    public CreateSchedulesResponse createAll(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody CreateSchedulesRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<CreateScheduleRequest> items = request.schedules();
        CreatedScheduleResult[] results = new CreatedScheduleResult[items.size()];
        List<Integer> batchedAt = new ArrayList<>();
        List<NewSchedule> batched = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            CreateScheduleRequest item = items.get(i);
            String invalid = invalidFields(item);
            if (invalid != null) {
                results[i] = CreatedScheduleResult.rejected(invalid);
                continue;
            }
            try {
                NewSchedule input =
                        item.toNewSchedule(scheduleNotes.accepted(userId, item.description(), item.fromCalendarSync()));
                List<CourseStopDraft> courseDrafts = item.courseStopDrafts();
                if (courseDrafts.isEmpty()) {
                    batchedAt.add(i);
                    batched.add(input);
                } else {
                    results[i] = CreatedScheduleResult.created(
                            responseFor(userId, createItinerary.create(userId, input, courseDrafts)));
                }
            } catch (DomainException rejected) {
                results[i] = CreatedScheduleResult.rejected(rejected.getMessage());
            }
        }
        List<CreateSchedules.Outcome> outcomes =
                batched.isEmpty() ? List.of() : createSchedules.createAll(userId, batched);
        for (int k = 0; k < outcomes.size(); k++) {
            CreateSchedules.Outcome outcome = outcomes.get(k);
            results[batchedAt.get(k)] = outcome.schedule()
                    .map(schedule -> CreatedScheduleResult.created(responseFor(userId, schedule)))
                    .orElseGet(() ->
                            CreatedScheduleResult.rejected(outcome.rejection().orElseThrow()));
        }
        return new CreateSchedulesResponse(List.of(results));
    }

    /** 묶음의 한 항목을 따로 잰다. 틀린 칸이 있으면 그 이름들(거절 사유), 없으면 {@code null}. */
    private static String invalidFields(Object item) {
        Set<String> invalid = BATCH_ITEM_VALIDATOR.validate(item).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toCollection(TreeSet::new));
        return invalid.isEmpty() ? null : "invalid fields: " + String.join(", ", invalid);
    }

    /** 여러 개의 상세(메모 포함). 없거나 볼 수 없는 id는 빠진 채 돌려준다. 아무것도 바꾸지 않는다. */
    @Override
    @PostMapping("/lookup")
    public LookupSchedulesResponse lookup(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody LookupSchedulesRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<ScheduleResponse> found = new ArrayList<>();
        for (UUID id : new LinkedHashSet<>(request.ids())) {
            try {
                found.add(responseFor(userId, viewSchedule.view(userId, id), null));
            } catch (DomainException unavailable) {
                // 없거나 볼 수 없는 일정은 빠진다. 부르는 쪽은 받은 id로 가린다.
            }
        }
        return new LookupSchedulesResponse(found);
    }

    /**
     * 여러 일정에 외부 캘린더 짝을 적는다. 한 건 수정(PATCH)의 짝 적기와 결과가 같다 — 내 개인 일정은 묶어서, 모임·함께하는 일정은
     * 하나씩({@link PairExternalCalendars}).
     */
    @Override
    @PostMapping("/external-calendar-pairs")
    public PairSchedulesResponse pairAll(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody PairSchedulesRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<SchedulePairRequest> items = request.pairs();
        PairedScheduleResult[] results = new PairedScheduleResult[items.size()];
        List<Integer> validAt = new ArrayList<>();
        List<PairRequest> pairs = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            SchedulePairRequest pair = items.get(i);
            String invalid = invalidFields(pair);
            if (invalid != null) {
                results[i] = new PairedScheduleResult(pair.scheduleId(), invalid);
                continue;
            }
            validAt.add(i);
            pairs.add(new PairRequest(
                    pair.scheduleId(),
                    new ExternalCalendarLink(pair.externalCalendarProvider(), pair.externalCalendarEventId())));
        }
        List<PairExternalCalendars.Outcome> outcomes =
                pairs.isEmpty() ? List.of() : pairExternalCalendars.pairAll(userId, pairs);
        for (int k = 0; k < outcomes.size(); k++) {
            PairExternalCalendars.Outcome outcome = outcomes.get(k);
            results[validAt.get(k)] = new PairedScheduleResult(
                    outcome.scheduleId(), outcome.rejection().orElse(null));
        }
        return new PairSchedulesResponse(List.of(results));
    }

    @Override
    @GetMapping("/{id}")
    public ScheduleResponse detail(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate occurrenceDate) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        return responseFor(userId, viewSchedule.view(userId, id), occurrenceDate);
    }

    @Override
    @PatchMapping("/{id}")
    public ScheduleResponse update(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateScheduleRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        request = withoutShiftCode(userId, id, request);
        guard.requireScheduleTitle(userId, id, request.title());
        // 메모가 비어 있으면 "그대로 두기"라 잴 것이 없다. 공유 일정은 소유자의 요금제로 잰다.
        String description = request.description() == null
                ? null
                : scheduleNotes.accepted(
                        scheduleAccess.of(userId, id).ownerId(), request.description(), request.fromCalendarSync());
        Schedule schedule =
                updateSharedSchedule.update(userId, id, request.toScheduleUpdate(description), request.version());
        return responseFor(userId, viewSchedule.viewedBy(userId, schedule), null);
    }

    /**
     * 캘린더 동기화가 밖(애플 ‘Omnime’ 캘린더)에서 읽어 온 제목이면 끝의 " · {약칭}"을 뗀다(Q5 ①). 앱은 개인 근무를 "근무 · N"으로
     * 내보내고 읽을 때 스스로 떼지만, 떼지 못한 채 오면 "근무 · N · N"이 되므로 서버도 한 번 더 지킨다. 사람이 저장한 제목은 건드리지
     * 않는다 — 동기화 요청만 본다.
     */
    private UpdateScheduleRequest withoutShiftCode(UUID userId, UUID id, UpdateScheduleRequest request) {
        if (!request.fromCalendarSync() || request.title() == null) {
            return request;
        }
        PersonalShift shift = viewSchedule.view(userId, id).schedule().personalShift();
        if (shift == null) {
            return request;
        }
        String stripped = PersonalShift.importedTitle(request.title(), shift.code());
        return stripped.equals(request.title()) ? request : request.withTitle(stripped);
    }

    @Override
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        deleteOrLeaveSchedule.delete(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * 함께하는 일정에서 나간다. 내 달력에서만 사라지고 다른 사람에게는 그대로 남는다. 소유자는 나갈 수 없다(409) — 소유자에게
     * 그것은 삭제다.
     */
    @Override
    @DeleteMapping("/{id}/members/me")
    public ResponseEntity<Void> leave(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        deleteOrLeaveSchedule.leave(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * 확정 일정 하나를 근거와 함께 그린다. 손으로 만든 일정에는 해석이 없어 근거가 비어 있다.
     *
     * <p>근거를 <b>목록</b>에는 싣지 않는다({@link ScheduleSummaryResponse}). 캘린더 한 화면이 수십
     * 건이고, 그 전부에 대해 해석과 자산을 읽는 것은 아무도 열어 보지 않을 값을 위한 비용이다.
     */
    private ScheduleResponse responseFor(UUID userId, Schedule schedule) {
        return responseFor(userId, schedule, (LocalDate) null, HiddenFields.none())
                .withCourseStops(courseStopsOf(
                        schedule, showsCourse(ScheduleRole.OWNER, null, schedule, () -> itineraries.idsFor(userId))))
                .withShift(shiftOf(
                        userId,
                        schedule,
                        showsShift(ScheduleRole.OWNER, null, schedule, () -> shiftTypes.shiftCategoryIds(userId))));
    }

    /**
     * 한 사람이 보는 일정. 카테고리·알림은 이미 그 사람의 것으로 갈아 끼워져 있고, 함께 보는 일정이면 누구와 함께인지와 마지막
     * 수정을 싣는다. 근거(원본 메시지·사진)는 소유자의 해석이라 함께하는 사람에게는 비어 간다 — 조회가 사용자 기준이다.
     */
    private ScheduleResponse responseFor(UUID userId, ViewedSchedule viewed, LocalDate occurrenceDate) {
        ScheduleResponse response = responseFor(userId, viewed.schedule(), occurrenceDate, viewed.hidden())
                .withVersion(viewed.version())
                .withCourseStops(courseStopsOf(
                        viewed.schedule(),
                        showsCourse(
                                viewed.access().role(),
                                viewed.ownerCategoryType(),
                                viewed.schedule(),
                                () -> itineraries.idsFor(userId))))
                .withShift(shiftOf(
                        userId,
                        viewed.schedule(),
                        showsShift(
                                viewed.access().role(),
                                viewed.ownerCategoryType(),
                                viewed.schedule(),
                                () -> shiftTypes.shiftCategoryIds(userId))));
        response = response.withTeam(ScheduleTeamResponse.of(teamBadges
                .badgeOf(userId, viewed.schedule().id(), viewed.access().teamPlace())
                .orElse(null)));
        if (!viewed.isShared()) {
            return response;
        }
        PeopleLens lens = lenses.of(userId);
        Map<UUID, String> names = viewSchedule.nicknamesOf(viewed);
        UUID ownerId = viewed.access().ownerId();
        return response.withSharing(
                new SharingResponse(
                        viewed.access().role().name(),
                        viewed.memberCount(),
                        lens.name(ownerId, names.get(ownerId)),
                        lens.blocked(ownerId),
                        viewed.hasLiveLink(),
                        viewed.liveLinkUntil() == null
                                ? null
                                : viewed.liveLinkUntil().atOffset(ZoneOffset.UTC),
                        viewed.ownerCategoryType(),
                        TogetherResponse.of(togetherRecent(userId, viewed.schedule()))),
                viewed.lastEdit() == null ? null : lastEditOf(userId, viewed.lastEdit(), names, lens));
    }

    private LastEditResponse lastEditOf(UUID userId, LastEdit lastEdit, Map<UUID, String> names, PeopleLens lens) {
        String photoUrl = PeoplePhotos.urlOf(photos.of(List.of(lastEdit.userId())), lastEdit.userId());
        return new LastEditResponse(
                lens.name(lastEdit.userId(), names.get(lastEdit.userId())),
                lens.photo(lastEdit.userId(), photoUrl),
                lastEdit.userId().equals(userId),
                lastEdit.at().atOffset(ZoneOffset.UTC),
                lens.blocked(lastEdit.userId()));
    }

    /**
     * 반복 일정의 {@code steps[].done}은 회차마다다 — {@code occurrenceDate}(원래 날짜)의 것, 없으면 "지금 회차"(오늘을
     * 포함해 그 뒤로 시작하는 첫 회차)의 것이다. 반복이 아니면 단계 그대로다.
     */
    private ScheduleResponse responseFor(
            UUID userId, Schedule schedule, LocalDate occurrenceDate, HiddenFields hidden) {
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            return responseFor(userId, schedule, hidden.applyToSteps(steps.forSchedule(schedule.id())), hidden);
        }
        LocalDate key = occurrenceDate;
        if (key == null) {
            ZoneId zone = zoneOf(userId);
            key = listScheduleOccurrences.currentKey(schedule, zone, LocalDate.now(clock.withZone(zone)));
        }
        return responseFor(userId, schedule, hidden.applyToSteps(steps.forOccurrence(schedule, key)), hidden);
    }

    private ScheduleResponse responseFor(
            UUID userId, Schedule schedule, List<ScheduleStep> stepList, HiddenFields hidden) {
        return ScheduleResponse.from(
                schedule,
                provenance.ofInterpretation(userId, schedule.interpretationId()).orElse(null),
                stepList,
                completions.forSchedule(schedule.id(), LocalDate.now(clock)),
                hidden.applyTo(listScheduleOccurrences
                        .overridesOf(userId, List.of(schedule))
                        .getOrDefault(schedule.id(), OccurrenceOverrides.none())));
    }

    private List<CourseStopResponse> courseStopsOf(Schedule schedule, boolean shows) {
        return shows ? CourseStopResponse.listOf(courseStops.forSchedule(schedule.id())) : List.of();
    }

    /** 목록의 여정마다 코스. 보일 일정만 한 번에 읽는다. */
    private Map<UUID, List<CourseStopResponse>> coursesOf(
            UUID userId, Collection<Schedule> schedules, Map<UUID, SharingBadge> badges, Map<UUID, TeamBadge> teams) {
        Set<UUID> mine = itineraries.idsFor(userId);
        List<UUID> shown = schedules.stream()
                .filter(schedule -> {
                    SharingBadge badge = badges.get(schedule.id());
                    TeamBadge team = teams.get(schedule.id());
                    String type = team != null
                            ? team.categoryType().name()
                            : badge == null ? null : badge.ownerCategoryType();
                    return showsCourse(badge == null ? ScheduleRole.OWNER : badge.role(), type, schedule, () -> mine);
                })
                .map(Schedule::id)
                .toList();
        Map<UUID, List<CourseStopResponse>> courses = new HashMap<>();
        courseStops
                .forSchedules(shown)
                .forEach((scheduleId, stops) -> courses.put(scheduleId, CourseStopResponse.listOf(stops)));
        return courses;
    }

    /**
     * 코스를 실을까. <b>소유자 종류의 성격이 여정일 때만</b>이다 — 여정에서 다른 성격으로 바꾼 일정은 표에 코스가 남아 있어도
     * 싣지 않는다(다시 여정으로 바꾸면 그대로 보인다). 함께하는 사람의 일정에는 그 사람의 종류가 끼워져 있으므로 소유자 종류의
     * 성격으로 가른다.
     */
    private static boolean showsCourse(
            ScheduleRole role, String ownerCategoryType, Schedule schedule, Supplier<Set<UUID>> myItineraries) {
        if (role != ScheduleRole.OWNER || schedule.categoryId() == null) {
            // 함께하는 일정은 소유자 종류의 성격으로, 모임 일정은 주인에게도 일정에 적힌 성격으로 가른다.
            return CategoryType.ITINERARY.name().equals(ownerCategoryType);
        }
        return schedule.categoryId() != null && myItineraries.get().contains(schedule.categoryId());
    }

    /** 연장은 보는 사람 자신이 남긴 것만 — 함께하는 사람이 주인의 근무를 봐도 주인의 연장은 실리지 않는다. */
    private PersonalShiftResponse shiftOf(UUID userId, Schedule schedule, boolean shows) {
        if (!shows || schedule.personalShift() == null) {
            return null;
        }
        return PersonalShiftResponse.of(
                schedule.personalShift(),
                shiftOvertimes.find(schedule.id(), userId).orElse(null));
    }

    /** 목록의 개인 근무마다 근무 표시. 근무 종류 id와 내 연장은 한 번씩만 읽는다. */
    private Map<UUID, PersonalShiftResponse> shiftsOf(
            UUID userId, Collection<Schedule> schedules, Map<UUID, SharingBadge> badges, Map<UUID, TeamBadge> teams) {
        if (schedules.stream().noneMatch(schedule -> schedule.personalShift() != null)) {
            return Map.of();
        }
        Set<UUID> mine = shiftTypes.shiftCategoryIds(userId);
        List<Schedule> shown = new ArrayList<>();
        for (Schedule schedule : schedules) {
            SharingBadge badge = badges.get(schedule.id());
            TeamBadge team = teams.get(schedule.id());
            String type = team != null ? team.categoryType().name() : badge == null ? null : badge.ownerCategoryType();
            if (showsShift(badge == null ? ScheduleRole.OWNER : badge.role(), type, schedule, () -> mine)) {
                shown.add(schedule);
            }
        }
        Map<UUID, ShiftOvertime> overtimes =
                shiftOvertimes.mineOf(userId, shown.stream().map(Schedule::id).toList());
        Map<UUID, PersonalShiftResponse> shifts = new HashMap<>();
        for (Schedule schedule : shown) {
            shifts.put(schedule.id(), PersonalShiftResponse.of(schedule.personalShift(), overtimes.get(schedule.id())));
        }
        return shifts;
    }

    /**
     * 근무 표시를 실을까. <b>주인 종류의 성격이 지금 근무이고 개인 근무 칸이 있을 때만</b>이다 — 종류를 근무에서 다른 성격으로 바꾸거나
     * 종류를 지우면 빠지고, 다시 근무로 바꾸면 돌아온다(화면 4-4). 판단을 서버가 하므로 앱 넷·위젯이 같은 답을 본다. 함께하는 사람은
     * 소유자 종류의 성격으로 가른다({@link #showsCourse}와 같다).
     */
    private static boolean showsShift(
            ScheduleRole role, String ownerCategoryType, Schedule schedule, Supplier<Set<UUID>> myShiftCategories) {
        if (schedule.personalShift() == null) {
            return false;
        }
        if (role != ScheduleRole.OWNER || schedule.categoryId() == null) {
            return CategoryType.SHIFT.name().equals(ownerCategoryType);
        }
        return myShiftCategories.get().contains(schedule.categoryId());
    }

    /** 이 사람에게 가린 칸. 공유 표시가 없는 일정(내 일정)은 가린 것이 없다. */
    private static HiddenFields hiddenOf(Map<UUID, SharingBadge> badges, UUID scheduleId) {
        SharingBadge badge = badges.get(scheduleId);
        return badge == null ? HiddenFields.none() : badge.hidden();
    }

    public record CreateScheduleRequest(
            @NotBlank @Size(max = 255) String title,
            /// 메모. 글자 수는 소유자의 요금제(`/me/plan`의 `limits.maxNotesLength`)로 막는다(402 SCHEDULE_NOTES_LIMIT).
            /// `fromCalendarSync`면 한도와 상관없이 받고 20,000자만 넘으면 자른다.
            String description,
            @NotNull OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            @NotBlank String timezone,
            @Size(max = 255) String location,
            @Size(max = 16) String color,
            UUID categoryId,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            /// 매주 반복이 도는 요일(1=월 … 7=일). 비워 두면 시작일의 요일이다.
            List<Integer> recurrenceWeekdays,
            /// "해마다" 기념일의 처음 해. 모르면 비워 둔다 — 그때는 D-수만 보인다.
            Integer anniversarySinceYear,
            /// "며칠째" 기념일의 회차들(100·200·1000). 반복이 아니라 목록이다.
            List<Integer> milestoneDays,
            /// 음력으로 고른 일정이면 그 음력 날(`calendar`는 지금 `KOREAN`만). `startAt`의 날(일정 시간대)이 이 음력 날이어야 한다(매년은 그해에
            /// 윤달이 없으면 평달·없는 30일이면 마지막 날, 매월은 없는 30일이면 마지막 날도 된다) —
            /// 아니면 400 LUNAR_DATE_MISMATCH, 자료 범위(음력 1900~2049년) 밖이면 400 LUNAR_OUT_OF_RANGE, 다른 달력이면 400
            /// LUNAR_CALENDAR_UNSUPPORTED. 비우면 양력이다.
            @Valid LunarBody lunar,
            @Size(max = 32) String externalCalendarProvider,
            @Size(max = 255) String externalCalendarEventId,
            /// 여정 일정의 코스. 일정과 한 트랜잭션으로 저장한다. 여정이 아닌 종류에 실으면 422 NOT_ITINERARY다.
            @Valid @Size(max = 100) List<@NotNull CourseStopRequest> courseStops,
            /// 기기 캘린더 동기화가 보낸 요청이면 참. 메모를 요금제 한도와 상관없이 받는다. 사용자가 저장한 것이면 거짓(기본값)이다 —
            /// 앱은 사용자 수정에도 외부 캘린더 짝을 실어 보내므로 짝으로는 둘을 가를 수 없다.
            boolean fromCalendarSync) {

        List<CourseStopDraft> courseStopDrafts() {
            return courseStops == null
                    ? List.of()
                    : courseStops.stream().map(CourseStopRequest::toDraft).toList();
        }

        /** @param acceptedDescription 길이 규칙을 지난 메모({@link ScheduleNotes#accepted}) */
        NewSchedule toNewSchedule(String acceptedDescription) {
            return new NewSchedule(
                    title,
                    acceptedDescription,
                    startAt,
                    endAt,
                    allDay,
                    timezone,
                    location,
                    color,
                    categoryId,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    new ExternalCalendarLink(externalCalendarProvider, externalCalendarEventId),
                    recurrenceWeekdays == null ? List.of() : recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays == null ? List.of() : milestoneDays,
                    LunarBody.toLunar(lunar));
        }
    }

    /** 묶음 하나에 담는 상한. 앱 기록 묶음({@code /v1/analytics})과 같다. */
    public static final int MAX_BATCH = 200;

    /** 형식이 틀린 항목만 거절하려고 항목마다 따로 잰다 — 목록에 {@code @Valid}를 걸면 하나 때문에 요청 전체가 400이 된다. */
    private static final Validator BATCH_ITEM_VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    public record CreateSchedulesRequest(
            @NotNull @Size(max = MAX_BATCH) List<@NotNull CreateScheduleRequest> schedules) {}

    /** 보낸 순서대로 하나씩. {@code schedule}과 {@code rejection} 가운데 하나만 찬다. */
    public record CreateSchedulesResponse(List<CreatedScheduleResult> results) {}

    public record CreatedScheduleResult(ScheduleResponse schedule, String rejection) {

        static CreatedScheduleResult created(ScheduleResponse schedule) {
            return new CreatedScheduleResult(schedule, null);
        }

        static CreatedScheduleResult rejected(String reason) {
            return new CreatedScheduleResult(null, reason);
        }
    }

    public record LookupSchedulesRequest(@NotNull @Size(max = MAX_BATCH) List<@NotNull UUID> ids) {}

    public record LookupSchedulesResponse(List<ScheduleResponse> schedules) {}

    public record PairSchedulesRequest(@NotNull @Size(max = MAX_BATCH) List<@NotNull SchedulePairRequest> pairs) {}

    public record SchedulePairRequest(
            @NotNull UUID scheduleId,
            @NotBlank @Size(max = 32) String externalCalendarProvider,
            @NotBlank @Size(max = 255) String externalCalendarEventId) {}

    /** 보낸 순서대로 하나씩. 적었으면 {@code rejection}이 비어 있다. */
    public record PairSchedulesResponse(List<PairedScheduleResult> results) {}

    public record PairedScheduleResult(UUID scheduleId, String rejection) {}

    /**
     * 부분 수정이라 {@code null}은 "그대로 두기"다. 그래서 <b>제목에 {@code @NotBlank}를 걸 수
     * 없다</b> — 생략과 빈 값이 구분되지 않는다. 빈 제목을 막는 일은 도메인이 하고, 생성과 수정이
     * 같은 규칙을 쓴다.
     *
     * <p>{@code clearCategory}와 {@code clearRecurrenceEndAt}이 있는 이유도 같다. 값을 <b>비우는</b>
     * 수정은 {@code null}로 표현할 수 없다.
     */
    public record UpdateScheduleRequest(
            @Size(max = 255) String title,
            /// 메모. 비우면 그대로 두고 잰 것도 없다. 길이 규칙은 생성과 같다.
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String timezone,
            @Size(max = 255) String location,
            @Size(max = 16) String color,
            UUID categoryId,
            boolean clearCategory,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            /// 매주 반복이 도는 요일(1=월 … 7=일). 비워 두면 시작일의 요일이다.
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            /// 음력으로 고른 일정이면 그 음력 날(`calendar`는 지금 `KOREAN`만). `startAt`의 날(일정 시간대)이 이 음력 날이어야 한다(매년은 그해에
            /// 윤달이 없으면 평달·없는 30일이면 마지막 날, 매월은 없는 30일이면 마지막 날도 된다) —
            /// 아니면 400 LUNAR_DATE_MISMATCH, 자료 범위(음력 1900~2049년) 밖이면 400 LUNAR_OUT_OF_RANGE, 다른 달력이면 400
            /// LUNAR_CALENDAR_UNSUPPORTED. 비우면 양력이다. 수정에서는 `startAt`을 함께 보내면 비운 것이 양력으로 바꾸기(음력 지우기)이고,
            /// `startAt` 없이 비우면 그대로 둔다. 매월·매년 반복이면 음력을 따라 돈다(윤달은 그해에 없으면 평달, 없는 30일은 그 달 마지막 날).
            @Valid LunarBody lunar,
            OffsetDateTime recurrenceEndAt,
            boolean clearRecurrenceEndAt,
            @Size(max = 32) String externalCalendarProvider,
            @Size(max = 255) String externalCalendarEventId,
            boolean clearExternalCalendar,
            /// 앱이 본 일정의 버전(상세 응답의 version). 실으면 그 사이 누가 바꿨을 때 아무것도 적지 않고 409
            /// SCHEDULE_CHANGED다. 비우면(옛 앱) 나중 저장이 이긴다.
            Long version,
            /// 기기 캘린더 동기화가 보낸 요청이면 참. 생성과 같다.
            boolean fromCalendarSync,
            /// 개인 근무의 시간대 바꾸기(D → N). 그 일정 종류(근무)의 시간대여야 한다(아니면 400 SHIFT_TYPE_NOT_FOUND). 바꾸면
            /// 약칭·이름·색을 새 시간대에서 다시 복사하고, 시각도 새 시간대로 그 근무 날에 채운다 — 함께 보낸 startAt·endAt이 지금과
            /// 다르면 그 시각을 따른다. 지금과 같은 시간대면 아무것도 다시 복사하지 않는다. 비우면 그대로 둔다. 소유자만 바꾼다.
            UUID shiftTypeId) {

        /** 제목만 바꾼 같은 요청 — 캘린더 동기화가 읽어 온 제목에서 근무 약칭을 뗄 때. */
        UpdateScheduleRequest withTitle(String newTitle) {
            return new UpdateScheduleRequest(
                    newTitle,
                    description,
                    startAt,
                    endAt,
                    allDay,
                    timezone,
                    location,
                    color,
                    categoryId,
                    clearCategory,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    recurrenceEndAt,
                    clearRecurrenceEndAt,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    clearExternalCalendar,
                    version,
                    fromCalendarSync,
                    shiftTypeId);
        }

        /** @param acceptedDescription 길이 규칙을 지난 메모({@link ScheduleNotes#accepted}). {@code null}이면 그대로 두기다 */
        ScheduleUpdate toScheduleUpdate(String acceptedDescription) {
            return new ScheduleUpdate(
                    title,
                    acceptedDescription,
                    startAt,
                    endAt,
                    allDay,
                    timezone,
                    location,
                    color,
                    categoryId,
                    clearCategory,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    recurrenceEndAt,
                    clearRecurrenceEndAt,
                    new ExternalCalendarLink(externalCalendarProvider, externalCalendarEventId),
                    clearExternalCalendar,
                    shiftTypeId,
                    lunarEdit());
        }

        /**
         * 음력을 어떻게 하나. 실었으면 그 값이다. 비웠으면 {@code startAt}을 함께 보낸 수정(앱의 편집 폼은 모든 칸을 싣는다)에서 양력으로 바꾸기다 —
         * 날을 다시 고른 폼이 음력을 싣지 않았으면 양력으로 고른 것이다. {@code startAt}도 없는 수정(알림·짝만 바꾸기)과 캘린더 동기화가 보낸
         * 수정은 음력을 그대로 둔다 — 동기화는 기기 캘린더에서 읽은 칸만 실어 음력을 모른다.
         */
        LunarEdit lunarEdit() {
            if (lunar != null) {
                return LunarEdit.set(lunar.toLunar());
            }
            return startAt != null && !fromCalendarSync ? LunarEdit.CLEAR : LunarEdit.KEEP;
        }
    }

    public record ScheduleResponse(
            UUID id,
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String timezone,
            String location,
            String color,
            UUID categoryId,
            String source,
            UUID interpretationId,
            String sourcePlatform,
            String sourceChannelName,
            String sourceExternalMessageId,
            String status,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            /// 음력으로 고른 일정이면 그 음력 날(달력·달·날·윤달). 양력 일정이면 없다. 매월·매년 반복이면 회차가 음력을 따른다.
            LunarBody lunar,
            String externalCalendarProvider,
            String externalCalendarEventId,
            String sourceMessage,
            List<SourceAssetResponse> sourceAssets,
            boolean readOnly,
            List<ScheduleStepResponse> steps,
            List<LocalDate> completedDates,
            long completedTotal,
            /// 반복 계열의 회차 예외 전부(원래 날짜 순). 반복이 아니거나 예외가 없으면 빈 배열이다. 목록(/range)과 같은 재료다.
            List<OccurrenceOverrideResponse> occurrenceOverrides,
            /// 함께 보는 일정이면 내 자리와 함께하는 사람 수. 공유하지 않는 일정이면 없다.
            SharingResponse sharing,
            /// 함께 보는 값을 마지막으로 바꾼 사람. 공유하지 않거나 만든 뒤 바뀐 적 없으면 없다.
            LastEditResponse lastEdit,
            /// 일정의 버전. 수정(PATCH)에 그대로 실어 보내면 그 사이 누가 바꿨을 때 409 SCHEDULE_CHANGED를 받는다.
            /// 상세·수정 응답에만 있다.
            Long version,
            /// 여정의 코스(날 → 시각, 없으면 뒤 → 적은 때). 여정이 아니면 빈 배열이다.
            List<CourseStopResponse> courseStops,
            /// 모임 일정이면 어느 모임(이름·색)이고 내 자리·성격·기다리는 다시 묻기. 모임 일정이 아니면 없다.
            ScheduleTeamResponse team,
            /// 개인 근무면 그 근무(약칭·이름·색·연장). 주인 종류의 성격이 지금 근무이고 넣을 때 고른 시간대가 있을 때만 있다.
            @JsonInclude(JsonInclude.Include.NON_NULL) PersonalShiftResponse shift) {

        /**
         * {@code sourceMessage}와 {@code sourceAssets}는 이 일정을 만들어 낸 입력이다 — 앱의 "원본 보기"가
         * 그것으로 그려진다. AI가 만들지 않은 일정에서는 앞이 비어 있고 뒤는 빈 배열이다.
         *
         * <p>{@code sourcePlatform} 계열이 <b>어디서 왔는지</b>라면 이 둘은 <b>무엇을 보고 만들었는지</b>다.
         * 메신저에서 온 일정은 둘 다 있고, 앱에서 사진을 올린 일정은 뒤만 있다.
         *
         * <p>{@code readOnly}가 참이면 외부 캘린더(네이버 예약 등)가 원본을 가진 일정이다. 고치거나 지우면
         * 403({@code SCHEDULE_READ_ONLY})다. 어느 캘린더에서 왔는지는 {@code sourcePlatform}(제공자 키)과
         * {@code sourceChannelName}(캘린더 이름)이 말한다 — 일정의 출처 칸이 아니라 캘린더 이음에서 읽은 값이다.
         *
         * <p>{@code source}는 {@link #wireSource}를 본다.
         */
        /** 막 만든 일정에는 단계도 완료 기록도 없다. 제안을 수락해 만든 일정이 이 길로 온다. */
        static ScheduleResponse from(Schedule schedule, Provenance provenance) {
            return from(schedule, provenance, OccurrenceOverrides.none());
        }

        /** 제안 수락·되돌리기의 응답. 하위 작업·완료 기록은 싣지 않지만 회차 예외는 싣는다 — 이번 회차만 반영했을 수 있다. */
        static ScheduleResponse from(Schedule schedule, Provenance provenance, OccurrenceOverrides overrides) {
            return from(schedule, provenance, List.of(), ScheduleCompletionLog.empty(), overrides);
        }

        static ScheduleResponse from(
                Schedule schedule,
                Provenance provenance,
                List<ScheduleStep> steps,
                ScheduleCompletionLog completions,
                OccurrenceOverrides overrides) {
            return new ScheduleResponse(
                    schedule.id(),
                    schedule.title(),
                    schedule.description(),
                    schedule.startAt(),
                    schedule.endAt(),
                    schedule.allDay(),
                    schedule.timezone().getId(),
                    schedule.location(),
                    schedule.color(),
                    schedule.categoryId(),
                    wireSource(schedule),
                    schedule.interpretationId(),
                    schedule.origin().platform(),
                    schedule.origin().channelName(),
                    schedule.origin().externalMessageId(),
                    ACTIVE_STATUS,
                    schedule.reminderMinutesBeforeList(),
                    schedule.recurrence(),
                    schedule.recurrenceEndAt(),
                    schedule.recurrenceWeekdays(),
                    schedule.anniversarySinceYear(),
                    schedule.milestoneDays(),
                    LunarBody.of(schedule.lunar()),
                    schedule.externalCalendar().provider(),
                    schedule.externalCalendar().eventId(),
                    provenance == null ? null : provenance.originalMessage(),
                    provenance == null ? List.of() : SourceAssetResponse.from(provenance.assets()),
                    schedule.isReadOnly(),
                    steps.stream().map(ScheduleStepResponse::from).toList(),
                    completions.recentDates(),
                    completions.total(),
                    OccurrenceOverrideResponse.listOf(overrides),
                    null,
                    null,
                    null,
                    List.of(),
                    null,
                    null);
        }

        /**
         * 응답의 {@code source}. 읽기 전용으로 가져온 일정(네이버 예약)은 {@code IMPORTED}로 싣는다 — 앱 1.12.0이 이 값을 보고
         * {@code sourcePlatform}·{@code sourceChannelName}으로 "어느 캘린더에서 가져옴"을 그린다. 저장된 출처는 {@code CALENDAR}이고
         * 아이폰에서 가져온 일정(고칠 수 있음)은 그대로 {@code CALENDAR}로 나간다(1.12.0은 이 값을 출처 없음으로 읽는다).
         *
         * <p>이 바꿔 싣기는 1.12.0이 {@code IMPORTED}를 읽는 동안만 둔다. 출처 칸을 {@code CALENDAR}로 읽는 앱이 최소 버전이 되면 지우고
         * 저장된 값을 그대로 싣는다.
         */
        static String wireSource(Schedule schedule) {
            return schedule.source() == ScheduleSource.CALENDAR && schedule.isReadOnly()
                    ? "IMPORTED"
                    : schedule.source().name();
        }

        ScheduleResponse withVersion(Long version) {
            return new ScheduleResponse(
                    id,
                    title,
                    description,
                    startAt,
                    endAt,
                    allDay,
                    timezone,
                    location,
                    color,
                    categoryId,
                    source,
                    interpretationId,
                    sourcePlatform,
                    sourceChannelName,
                    sourceExternalMessageId,
                    status,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    sourceMessage,
                    sourceAssets,
                    readOnly,
                    steps,
                    completedDates,
                    completedTotal,
                    occurrenceOverrides,
                    sharing,
                    lastEdit,
                    version,
                    courseStops,
                    team,
                    shift);
        }

        ScheduleResponse withCourseStops(List<CourseStopResponse> courseStops) {
            return new ScheduleResponse(
                    id,
                    title,
                    description,
                    startAt,
                    endAt,
                    allDay,
                    timezone,
                    location,
                    color,
                    categoryId,
                    source,
                    interpretationId,
                    sourcePlatform,
                    sourceChannelName,
                    sourceExternalMessageId,
                    status,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    sourceMessage,
                    sourceAssets,
                    readOnly,
                    steps,
                    completedDates,
                    completedTotal,
                    occurrenceOverrides,
                    sharing,
                    lastEdit,
                    version,
                    courseStops,
                    team,
                    shift);
        }

        ScheduleResponse withTeam(ScheduleTeamResponse team) {
            return new ScheduleResponse(
                    id,
                    title,
                    description,
                    startAt,
                    endAt,
                    allDay,
                    timezone,
                    location,
                    color,
                    categoryId,
                    source,
                    interpretationId,
                    sourcePlatform,
                    sourceChannelName,
                    sourceExternalMessageId,
                    status,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    sourceMessage,
                    sourceAssets,
                    readOnly,
                    steps,
                    completedDates,
                    completedTotal,
                    occurrenceOverrides,
                    sharing,
                    lastEdit,
                    version,
                    courseStops,
                    team,
                    shift);
        }

        ScheduleResponse withShift(PersonalShiftResponse shift) {
            return new ScheduleResponse(
                    id,
                    title,
                    description,
                    startAt,
                    endAt,
                    allDay,
                    timezone,
                    location,
                    color,
                    categoryId,
                    source,
                    interpretationId,
                    sourcePlatform,
                    sourceChannelName,
                    sourceExternalMessageId,
                    status,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    sourceMessage,
                    sourceAssets,
                    readOnly,
                    steps,
                    completedDates,
                    completedTotal,
                    occurrenceOverrides,
                    sharing,
                    lastEdit,
                    version,
                    courseStops,
                    team,
                    shift);
        }

        ScheduleResponse withSharing(SharingResponse sharing, LastEditResponse lastEdit) {
            return new ScheduleResponse(
                    id,
                    title,
                    description,
                    startAt,
                    endAt,
                    allDay,
                    timezone,
                    location,
                    color,
                    categoryId,
                    source,
                    interpretationId,
                    sourcePlatform,
                    sourceChannelName,
                    sourceExternalMessageId,
                    status,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    sourceMessage,
                    sourceAssets,
                    readOnly,
                    steps,
                    completedDates,
                    completedTotal,
                    occurrenceOverrides,
                    sharing,
                    lastEdit,
                    version,
                    courseStops,
                    team,
                    shift);
        }
    }

    /**
     * 함께 보는 일정에서 내 자리. 소유자에게는 함께하는 사람이 없어도 켜진 링크가 있으면 있다("공유 중").
     *
     * @param role {@code OWNER}·{@code EDITOR}·{@code CHECKER}·{@code VIEWER}
     * @param memberCount 함께하는 사람 수(소유자 제외)
     * @param ownerName 소유자의 닉네임. 익명화된 사람이거나 차단 관계인 사람이면 비어 있다
     * @param ownerBlocked 소유자가 내가 차단한 사람이다(차단할 때 그대로 두기로 한 일정) — 이름 대신 "차단한 사용자"
     * @param hasLiveLink 켜진 링크가 있는가. 소유자에게만 참일 수 있다
     * @param liveLinkUntil 켜진 링크 중 가장 늦게 끝나는 것의 끝 — 앱의 "링크가 오후 4:25까지 켜져 있어요". 켜진 링크가 없거나
     *     끄기 전까지 켜 두는 링크가 있으면 비어 있다
     * @param categoryType 소유자 종류의 성격({@code PLAIN}·{@code TODO}·{@code CHALLENGE}·{@code ANNIVERSARY}). 함께하는 사람에게만
     *     있고, 소유자가 종류를 정하지 않았으면 비어 있다. 종류 이름·색·id는 싣지 않는다 — 앱은 이것으로 체크·연속·D-day를 그린다
     */
    public record SharingResponse(
            String role,
            int memberCount,
            String ownerName,
            boolean ownerBlocked,
            boolean hasLiveLink,
            OffsetDateTime liveLinkUntil,
            String categoryType,
            TogetherResponse together) {}

    /**
     * 함께하는 챌린지. 공유된 챌린지에서만 있다 — 사람마다 체크하고 셀 사람이 모두 체크하면 그 회차가 완료다(완료는
     * {@code completedDates}에 든다).
     *
     * @param participants 지금 체크할 수 있는 사람 수(공유한 사람 포함). 체크가 없는 회차(오늘 등)의 분모다
     * @param days 체크가 하나라도 있는 회차만, 날짜 순
     */
    public record TogetherResponse(int participants, List<TogetherDayResponse> days) {

        static TogetherResponse of(TogetherView view) {
            return view == null
                    ? null
                    : new TogetherResponse(
                            view.participants(),
                            view.days().stream()
                                    .map(day ->
                                            new TogetherDayResponse(day.date(), day.checked(), day.of(), day.mine()))
                                    .toList());
        }
    }

    /**
     * 함께하는 챌린지의 한 회차.
     *
     * @param date 회차의 원래 날짜(완료 기록의 키)
     * @param checked 그 회차에 셀 사람 중 체크한 사람 수
     * @param of 그 회차에 셀 사람 수 — 그 회차가 시작할 때 이미 있었고 끝날 때까지 남은 사람과 공유한 사람
     * @param mine 내가 체크했는가
     */
    public record TogetherDayResponse(LocalDate date, int checked, int of, boolean mine) {}

    /**
     * 함께 보는 값을 마지막으로 바꾼 사람. 카테고리·알림(각자의 것)과 사람·링크 관리는 수정이 아니다.
     *
     * @param name 닉네임. 익명화된 사람이면 비어 있다
     * @param photoUrl 그 사람의 프로필 사진 공개 주소. 사진이 없거나 탈퇴한 사람이면 비어 있다
     * @param byMe 내가 바꿨는가 — 앱이 "나"로 그린다
     */
    /** @param blocked 마지막으로 고친 사람이 내가 차단한 사람이다 — 이름·사진은 없다 */
    public record LastEditResponse(String name, String photoUrl, boolean byMe, OffsetDateTime at, boolean blocked) {}

    /**
     * 회차 예외 하나. {@code date}는 원래 날짜(사용자 시간대)이고 완료 기록·편집의 키다.
     *
     * <p>지운 회차({@code cancelled})는 다른 칸이 모두 비어 있다. 옮긴 회차는 {@code startAt}·{@code endAt}·{@code allDay}가
     * 있고, 이 회차만의 이름·장소는 {@code title}·{@code location}이다(비면 계열의 것). {@code location}이 빈 글이면 "이
     * 회차는 장소 없음"이다.
     */
    public record OccurrenceOverrideResponse(
            LocalDate date,
            boolean cancelled,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String title,
            String location) {

        static OccurrenceOverrideResponse from(OccurrenceOverride override) {
            return new OccurrenceOverrideResponse(
                    override.date(),
                    override.cancelled(),
                    override.startAt(),
                    override.endAt(),
                    override.allDay(),
                    override.title(),
                    override.location());
        }

        /** {@code null}은 "싣지 않음"이다 — {@code /occurrences}가 계열의 둘째 줄부터 이 칸을 비운다. */
        static List<OccurrenceOverrideResponse> listOf(OccurrenceOverrides overrides) {
            if (overrides == null) {
                return null;
            }
            return overrides.all().stream()
                    .map(OccurrenceOverrideResponse::from)
                    .toList();
        }
    }

    /**
     * @param content 마감이 늦은 것부터. 최근 90일 안의 것을 한 번에 100건까지다(schedule.overdue.*)
     * @param total 잘리기 전의 전체 수(90일 안). 화면의 "밀린 일 3"이 이 값이다
     */
    public record OverdueScheduleResponse(List<ScheduleSummaryResponse> content, long total) {}

    /** 단계 하나. 날짜가 없다 — 날은 위의 마감 하나뿐이다. */
    public record ScheduleStepResponse(UUID id, String title, int sortOrder, boolean done) {

        static ScheduleStepResponse from(ScheduleStep step) {
            return new ScheduleStepResponse(step.id(), step.title(), step.sortOrder(), step.isDone());
        }
    }

    /** 순서는 받은 차례다. 그래서 제목만 받는다 — 번호를 받으면 빠진 번호와 겹친 번호가 들어온다. */
    public record ReplaceStepsRequest(@NotNull List<@NotBlank @Size(max = 255) String> titles) {}

    /**
     * @param occurrenceDate 반복 일정에서 체크할 회차의 원래 날짜. 비었으면(옛 앱) "지금 회차"다. 반복이 아니면 보지 않는다
     */
    public record StepDoneRequest(@NotNull Boolean done, LocalDate occurrenceDate) {}

    /**
     * 음력 날 — 일정 만들기·고치기 요청과 일정 응답이 같은 모양으로 싣는다. 해는 싣지 않는다(시작 시각의 날이 그 해다).
     *
     * @param calendar 어느 나라 음력인가. 지금은 {@code KOREAN}만 받는다(아니면 400 LUNAR_CALENDAR_UNSUPPORTED)
     * @param month 음력 달(1~12)
     * @param day 음력 일(1~30)
     * @param leap 윤달인가
     */
    public record LunarBody(
            String calendar,
            @NotNull @Min(1) @Max(12) Integer month,
            @NotNull @Min(1) @Max(30) Integer day,
            boolean leap) {

        static LunarBody of(ScheduleLunar lunar) {
            return lunar == null
                    ? null
                    : new LunarBody(lunar.calendar().name(), lunar.month(), lunar.day(), lunar.leap());
        }

        static ScheduleLunar toLunar(LunarBody body) {
            return body == null ? null : body.toLunar();
        }

        ScheduleLunar toLunar() {
            return new ScheduleLunar(LunarCalendarKind.require(calendar), month, day, leap);
        }
    }

    /**
     * 여정의 코스 한 줄.
     *
     * @param day 여정의 날 중 하루
     * @param time 벽시계 시각({@code HH:mm}, 시간대 없음). 없으면 그날의 "시간 미정"이다
     */
    public record CourseStopResponse(
            UUID id,
            LocalDate day,
            @JsonFormat(pattern = "HH:mm") LocalTime time,
            String title,
            String location,
            String memo) {

        static List<CourseStopResponse> listOf(List<CourseStop> stops) {
            return stops.stream()
                    .map(stop -> new CourseStopResponse(
                            stop.id(), stop.day(), stop.time(), stop.title(), stop.location(), stop.memo()))
                    .toList();
        }
    }

    /**
     * 코스 한 줄을 적거나 통째로 고친다. 글자 수 한도(이름 40·장소 100·메모 200)는 서버 설정이 정하고, 여기서는 칸의 폭만 막는다.
     *
     * <p>{@code time}을 글로 받아 모양을 직접 본다. {@code LocalTime}으로 받으면 {@code "24:00"}이 다음 날 0시가 아니라 그날
     * {@code 00:00}으로 조용히 읽히고, 빈 글은 "시간 미정"이 된다(경계값 시험, 2026-09-27) — 둘 다 보낸 사람이 뜻한 값이 아니다.
     *
     * @param time {@code HH:mm}(00:00~23:59). 비우면(null) "시간 미정"
     */
    public record CourseStopRequest(
            @NotNull LocalDate day,
            @Pattern(regexp = "([01]\\d|2[0-3]):[0-5]\\d", message = "time must be HH:mm (00:00-23:59)") String time,
            @NotBlank @Size(max = 255) String title,
            @Size(max = 255) String location,
            @Size(max = 255) String memo) {

        CourseStopDraft toDraft() {
            return new CourseStopDraft(day, time == null ? null : LocalTime.parse(time), title, location, memo);
        }
    }

    public record AddCourseStopsRequest(
            @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid CourseStopRequest> stops) {}

    /**
     * 목록 항목은 상세보다 가볍다. 본문 성격의 필드({@code description}, 근거)는 담지 않는다.
     *
     * <p><b>미리 알림은 담는다.</b> 앱이 알림을 기기에 예약하려면 목록을 훑으면서 각 일정이 언제
     * 울려야 하는지를 알아야 하는데, 상세에만 있으면 수십 건을 하나씩 다시 물어야 한다. 무게로 보면
     * {@code description}과 성격이 다르다 — 대개 비어 있고, 있어도 정수 몇 개다.
     *
     * <p><b>외부 캘린더와의 짝도 담는다.</b> 같은 이유다. 동기화는 목록을 훑으며 "이 이벤트는 이미
     * 들여온 것인가"를 물어야 하는데, 상세에만 있으면 한 번 맞춰 보기 위해 수십 건을 하나씩 다시
     * 물어야 한다. 두 칸은 대개 비어 있고 짧다.
     */
    public record ScheduleSummaryResponse(
            UUID id,
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String location,
            String color,
            UUID categoryId,
            String status,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            /// 음력으로 고른 일정이면 그 음력 날(달력·달·날·윤달). 양력 일정이면 없다. 매월·매년 반복이면 회차가 음력을 따른다.
            LunarBody lunar,
            String externalCalendarProvider,
            String externalCalendarEventId,
            boolean readOnly,
            List<LocalDate> completedDates,
            int stepTotal,
            int stepDone,
            /// 반복 계열의 회차 예외 전부(원래 날짜 순, 기간과 상관없이). 반복이 아니거나 예외가 없으면 빈 배열이다.
            /// {@code /occurrences}에서는 계열의 첫 줄에만 있고 같은 계열의 다음 줄은 {@code null}이다.
            List<OccurrenceOverrideResponse> occurrenceOverrides,
            /// 공유 중인 일정이면 내 자리와 함께하는 사람 수. 공유하지 않는 일정이면 없다.
            SharingSummaryResponse sharing,
            /// 여정의 코스 전부. 예정 탭·위젯이 오늘 코스를 그리고, 애플 캘린더 동기화가 코스 변경을 알아채는 재료다. 여정이 아니면 빈 배열이다.
            List<CourseStopResponse> courseStops,
            /// 모임 일정이면 어느 모임(이름·색)이고 내 자리·성격·기다리는 다시 묻기. 모임 일정이 아니면 없다.
            ScheduleTeamResponse team,
            /// 개인 근무면 그 근무(약칭·이름·색·연장). 주인 종류의 성격이 지금 근무이고 넣을 때 고른 시간대가 있을 때만 있다.
            @JsonInclude(JsonInclude.Include.NON_NULL) PersonalShiftResponse shift) {

        static ScheduleSummaryResponse from(Schedule schedule) {
            return from(schedule, List.of(), ScheduleStepProgress.none(), OccurrenceOverrides.none());
        }

        static ScheduleSummaryResponse from(
                Schedule schedule,
                List<LocalDate> completedDates,
                ScheduleStepProgress progress,
                OccurrenceOverrides overrides) {
            return new ScheduleSummaryResponse(
                    schedule.id(),
                    schedule.title(),
                    schedule.startAt(),
                    schedule.endAt(),
                    schedule.allDay(),
                    schedule.location(),
                    schedule.color(),
                    schedule.categoryId(),
                    ACTIVE_STATUS,
                    schedule.reminderMinutesBeforeList(),
                    schedule.recurrence(),
                    schedule.recurrenceEndAt(),
                    schedule.recurrenceWeekdays(),
                    schedule.anniversarySinceYear(),
                    schedule.milestoneDays(),
                    LunarBody.of(schedule.lunar()),
                    schedule.externalCalendar().provider(),
                    schedule.externalCalendar().eventId(),
                    schedule.isReadOnly(),
                    completedDates,
                    progress.total(),
                    progress.done(),
                    OccurrenceOverrideResponse.listOf(overrides),
                    null,
                    List.of(),
                    null,
                    null);
        }

        ScheduleSummaryResponse withSharing(SharingSummaryResponse sharing) {
            return new ScheduleSummaryResponse(
                    id,
                    title,
                    startAt,
                    endAt,
                    allDay,
                    location,
                    color,
                    categoryId,
                    status,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    readOnly,
                    completedDates,
                    stepTotal,
                    stepDone,
                    occurrenceOverrides,
                    sharing,
                    courseStops,
                    team,
                    shift);
        }

        ScheduleSummaryResponse withTeam(ScheduleTeamResponse team) {
            return new ScheduleSummaryResponse(
                    id,
                    title,
                    startAt,
                    endAt,
                    allDay,
                    location,
                    color,
                    categoryId,
                    status,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    readOnly,
                    completedDates,
                    stepTotal,
                    stepDone,
                    occurrenceOverrides,
                    sharing,
                    courseStops,
                    team,
                    shift);
        }

        ScheduleSummaryResponse withShift(PersonalShiftResponse shift) {
            return new ScheduleSummaryResponse(
                    id,
                    title,
                    startAt,
                    endAt,
                    allDay,
                    location,
                    color,
                    categoryId,
                    status,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    readOnly,
                    completedDates,
                    stepTotal,
                    stepDone,
                    occurrenceOverrides,
                    sharing,
                    courseStops,
                    team,
                    shift);
        }

        ScheduleSummaryResponse withCourseStops(List<CourseStopResponse> courseStops) {
            return new ScheduleSummaryResponse(
                    id,
                    title,
                    startAt,
                    endAt,
                    allDay,
                    location,
                    color,
                    categoryId,
                    status,
                    reminderMinutesBeforeList,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    lunar,
                    externalCalendarProvider,
                    externalCalendarEventId,
                    readOnly,
                    completedDates,
                    stepTotal,
                    stepDone,
                    occurrenceOverrides,
                    sharing,
                    courseStops,
                    team,
                    shift);
        }
    }

    /**
     * 모임 일정의 모임 표시. 모임 일정에는 개인 종류도 색도 없다 — 색은 {@code color}(모임 색), 동작(체크·D-day·코스)은
     * {@code categoryType}(성격)이다. 공유 표시({@code sharing})는 지금처럼 함께 싣지만 앱은 이것이 있으면 공유가 아니라 모임으로
     * 그린다.
     *
     * @param myPlace {@code CREATOR}·{@code PARTICIPANT}·{@code INVITED}·{@code DECLINED}·{@code APPLIED}·{@code CAN_APPLY}·
     *     {@code APPLY_DECLINED}·{@code VIEW_ONLY}·{@code REMOVED}. 화면 버튼이 이것으로 정해진다
     * @param categoryType {@code PLAIN}·{@code TODO}·{@code CHALLENGE}·{@code ANNIVERSARY}·{@code ITINERARY}
     * @param reconfirm 나에게 기다리는 다시 묻기 — 앱의 "다시 답해 주세요"
     * @param pendingApplicationCount 기다리는 참여 신청 수. 일정 주인의 상세에만 있다
     * @param handedOver 만든 사람이 모임을 떠나 주인이 넘어갔다 — 앱의 "만든 사람이 모임을 나가서 ‘…’ 님이 관리해요"
     * @param participantsCanEdit 참여자도 수정할 수 있다(앱의 "참여자도 수정할 수 있어요"). 거짓이면 참여자의 {@code role}은
     *     {@code CHECKER}다 — 체크·자기 알림만. 주인에게는 토글의 지금 값이다
     * @param shift 근무표가 만든 근무면 그 근무(월 보기 약칭·상세의 "오픈 · 바리스타"). 근무가 아니면 빠진다. 근무의
     *     {@code categoryType}은 그대로 {@code PLAIN}이라 이 칸을 모르는 앱에는 평범한 모임 일정으로 보인다. 근무는 근무표에서만 바뀐다 —
     *     앱의 고치기·지우기는 403 {@code SCHEDULE_READ_ONLY}이고 자기 알림만 바꾼다
     */
    public record ScheduleTeamResponse(
            UUID id,
            String name,
            String color,
            String myPlace,
            String categoryType,
            ReconfirmResponse reconfirm,
            Integer pendingApplicationCount,
            boolean handedOver,
            boolean participantsCanEdit,
            @JsonInclude(JsonInclude.Include.NON_NULL) ScheduleShiftResponse shift) {

        static ScheduleTeamResponse of(TeamBadge badge) {
            return badge == null
                    ? null
                    : new ScheduleTeamResponse(
                            badge.teamId(),
                            badge.name(),
                            badge.color(),
                            badge.myPlace().name(),
                            badge.categoryType().name(),
                            ReconfirmResponse.of(badge.reconfirm()),
                            badge.pendingApplications(),
                            badge.handedOver(),
                            badge.participantsCanEdit(),
                            ScheduleShiftResponse.of(badge.shift()));
        }
    }

    /**
     * 개인 근무 표시(개인 근무 서버 설계 5-4). 모임 근무({@code team.shift})와 칸 이름은 같지만 자리가 다르다 — 맨 위에 있다. 띠 글자
     * "일정 이름 · 약칭"은 앱이 {@code title + " · " + code}로 만든다(서버 제목에 약칭을 붙여 저장하지 않는다).
     *
     * @param typeId 넣을 때 고른 근무 시간대. 그 시간대를 지웠으면 빠진다(약칭·이름·색은 남는다)
     * @param code 넣을 때의 약칭("N")
     * @param name 넣을 때의 이름("나이트") — 상세의 "나이트(N) · 23:00 ~ 다음 날 07:00"
     * @param color 넣을 때의 색. 없으면 빠진다
     * @param breakMinutes 넣을 때 시간대에서 복사한 휴게(분) — 근무 시간 합계는 길이 − 휴게. 시간대를 나중에 고쳐도 그대로다. 이 칸이
     *     생기기 전에 넣었고 그때 시간대가 이미 지워진 근무는 빠진다
     * @param overtime 보는 사람 자신이 남긴 연장. 없으면 빠진다 — 함께하는 사람에게는 늘 빠진다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PersonalShiftResponse(
            UUID typeId, String code, String name, String color, Integer breakMinutes, OvertimeResponse overtime) {

        static PersonalShiftResponse of(PersonalShift shift, ShiftOvertime mine) {
            return shift == null
                    ? null
                    : new PersonalShiftResponse(
                            shift.typeId(),
                            shift.code(),
                            shift.name(),
                            shift.color(),
                            shift.breakMinutes(),
                            OvertimeResponse.of(mine));
        }
    }

    /**
     * 근무의 연장 — 시각이 아니라 길이다. 근무가 끝나는 시각(BEFORE면 시작 시각)에서 이어 그린다.
     *
     * @param minutes 분(1~720)
     * @param side {@code AFTER}(근무 끝 뒤) · {@code BEFORE}(근무 시작 전, 조기 출근)
     * @param note 한 줄 메모. 없으면 빠진다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record OvertimeResponse(int minutes, String side, String note) {

        static OvertimeResponse of(ShiftOvertime overtime) {
            return overtime == null
                    ? null
                    : new OvertimeResponse(overtime.minutes(), overtime.side().name(), overtime.note());
        }
    }

    /**
     * 근무 표시.
     *
     * @param rosterTitle 근무표 이름 — 상세의 "카페팀 · 12월 근무표"
     * @param code 근무 약칭("D") — 월 보기의 날짜 아래
     * @param name 근무 이름("오픈")
     * @param positionName 포지션 이름("바리스타"). 포지션 없는 근무 규칙이면 빠진다
     * @param color 근무 규칙에 적힌 색 이름. 없으면 빠진다
     * @param breakMinutes 근무 규칙의 휴게(분) — 근무 시간 합계는 길이 − 휴게. 그 근무표에 담긴 근무 규칙의 값이고 늘 있다(없으면 0)
     * @param swap 이 근무에 진행 중인 근무 바꾸기 — 근무 상세의 "바꾸는 중 · 서연의 수락을 기다려요 ›". 그 요청의 두 사람과 모임장에게만,
     *     없으면 빠진다(게시된 표의 {@code assignments[].swap}과 같은 범위)
     * @param overtime 보는 사람 자신이 이 근무에 남긴 연장 — 배정된 멤버 본인에게만. 모임장·다른 멤버에게는 빠진다. 없으면 빠진다
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ScheduleShiftResponse(
            UUID rosterId,
            String rosterTitle,
            String code,
            String name,
            String positionName,
            String color,
            int breakMinutes,
            ShiftSwapResponse swap,
            OvertimeResponse overtime) {

        static ScheduleShiftResponse of(ShiftBadge shift) {
            return shift == null
                    ? null
                    : new ScheduleShiftResponse(
                            shift.rosterId(),
                            shift.rosterTitle(),
                            shift.code(),
                            shift.name(),
                            shift.positionName(),
                            shift.color(),
                            shift.breakMinutes(),
                            ShiftSwapResponse.of(shift.swap()),
                            OvertimeResponse.of(shift.overtime()));
        }
    }

    /**
     * 근무에 진행 중인 근무 바꾸기. 누르면 {@code GET /v1/roster-swaps/{id}}.
     *
     * @param kind SWAP · GIVE · OPEN_CALL
     * @param status PENDING_ACCEPT · PENDING_APPROVAL
     * @param counterpartId 근무 주인의 상대. 대신할 사람 찾기를 아직 아무도 맡지 않았으면 빠진다
     * @param counterpartName 상대의 이름. 보는 사람과 차단 관계면 빠진다(모임장은 늘 본다)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ShiftSwapResponse(UUID id, String kind, String status, UUID counterpartId, String counterpartName) {

        static ShiftSwapResponse of(ShiftSwap swap) {
            return swap == null
                    ? null
                    : new ShiftSwapResponse(
                            swap.id(), swap.kind(), swap.status(), swap.counterpartId(), swap.counterpartName());
        }
    }

    /**
     * @param series 계열 전체에 대한 다시 묻기가 기다린다
     * @param occurrenceDates 회차 하나에 대한 다시 묻기가 기다리는 회차(원래 날짜), 이른 차례
     */
    public record ReconfirmResponse(boolean series, List<LocalDate> occurrenceDates) {

        static ReconfirmResponse of(Reconfirm reconfirm) {
            return new ReconfirmResponse(reconfirm.series(), reconfirm.occurrenceDates());
        }
    }

    /**
     * 목록 한 줄의 공유 표시. 앱이 제목 옆 사람 아이콘과 "N명과 함께"를 그린다. 누구와인지(닉네임)는 상세에만 있다. 소유자의
     * 일정은 함께하는 사람이 없어도 켜진 링크가 있으면 붙는다.
     *
     * @param role {@code OWNER}·{@code EDITOR}·{@code CHECKER}·{@code VIEWER}
     * @param memberCount 함께하는 사람 수(소유자 제외)
     * @param hasLiveLink 켜진 링크가 있는가. 소유자에게만 참일 수 있다
     * @param liveLinkUntil 켜진 링크 중 가장 늦게 끝나는 것의 끝. 켜진 링크가 없거나 끄기 전까지 켜 두는 링크가 있으면 비어 있다
     * @param categoryType 소유자 종류의 성격. 함께하는 사람에게만 있다({@link SharingResponse#categoryType()})
     */
    public record SharingSummaryResponse(
            String role,
            int memberCount,
            boolean hasLiveLink,
            OffsetDateTime liveLinkUntil,
            String categoryType,
            TogetherResponse together) {

        static SharingSummaryResponse of(SharingBadge badge) {
            return of(badge, null);
        }

        static SharingSummaryResponse of(SharingBadge badge, TogetherView together) {
            return badge == null
                    ? null
                    : new SharingSummaryResponse(
                            badge.role().name(),
                            badge.memberCount(),
                            badge.hasLiveLink(),
                            badge.liveLinkUntil() == null
                                    ? null
                                    : badge.liveLinkUntil().atOffset(ZoneOffset.UTC),
                            badge.ownerCategoryType(),
                            TogetherResponse.of(together));
        }
    }

    /**
     * 기간 안의 회차 하나. 칸은 {@link ScheduleSummaryResponse}와 같고(계열의 {@code startAt}·{@code endAt}·{@code title}은
     * 계열 첫 회차 그대로다) 이 회차의 모습이 더 붙는다.
     *
     * @param occurrenceStartAt 이 회차의 시작. 계열과 같은 벽시계 시각이고, 옮긴 회차는 옮긴 시각이다
     * @param occurrenceEndAt 이 회차의 끝. 계열과 같은 길이다(옮긴 회차는 자기 끝)
     * @param occurrenceDate 이 회차가 시작하는 날(사용자 시간대)
     * @param originalDate 이 회차의 원래 날짜 — 완료 기록·하위 작업 체크·"이 회차만" 편집의 키. 옮기지 않았으면
     *     {@code occurrenceDate}와 같다
     * @param occurrenceTitle 이 회차의 이름(이 회차만 바꾼 이름이 없으면 계열의 이름)
     * @param occurrenceLocation 이 회차의 장소(이 회차만 바꾼 장소가 없으면 계열의 장소)
     * @param occurrenceAllDay 이 회차가 종일인가. 옮긴 회차는 계열과 다를 수 있다
     * @param overridden 이 회차에 예외가 있는가(옮김·이름·장소)
     */
    public record ScheduleOccurrenceResponse(
            @JsonUnwrapped ScheduleSummaryResponse schedule,
            OffsetDateTime occurrenceStartAt,
            OffsetDateTime occurrenceEndAt,
            LocalDate occurrenceDate,
            LocalDate originalDate,
            String occurrenceTitle,
            String occurrenceLocation,
            boolean occurrenceAllDay,
            boolean overridden) {

        static ScheduleOccurrenceResponse from(
                ScheduleOccurrence occurrence,
                List<LocalDate> completedDates,
                ScheduleStepProgress progress,
                OccurrenceOverrides overrides,
                SharingSummaryResponse sharing,
                List<CourseStopResponse> courseStops,
                ScheduleTeamResponse team,
                PersonalShiftResponse shift) {
            return new ScheduleOccurrenceResponse(
                    ScheduleSummaryResponse.from(occurrence.schedule(), completedDates, progress, overrides)
                            .withSharing(sharing)
                            .withCourseStops(courseStops)
                            .withTeam(team)
                            .withShift(shift),
                    occurrence.startAt(),
                    occurrence.endAt(),
                    occurrence.date(),
                    occurrence.originalDate(),
                    occurrence.title(),
                    occurrence.location(),
                    occurrence.allDay(),
                    occurrence.overridden());
        }
    }

    /**
     * {@code totalElements}는 <b>{@code GET /v1/schedules/search}의 첫 페이지에서만</b> 값이 있다.
     * 검색 화면이 "37개 찾았어요"를 그리는 데 쓰는 값이라 조건에 맞는 전체 개수이고 {@code limit}과
     * 무관하다.
     *
     * <p>{@code GET /v1/schedules}와 검색의 두 번째 이후 페이지에서는 {@code null}이다. 목록 조회는
     * 캘린더의 페이징 경로라 총 개수를 쓰지 않으며, 매 호출마다 {@code COUNT(*)}를 물리는 것은 이득
     * 없는 비용이다. 검색도 첫 페이지에서 한 번만 세고 클라이언트가 그 값을 들고 간다.
     *
     * <p>두 엔드포인트가 같은 항목({@link ScheduleSummaryResponse})을 돌려주므로 응답 타입을 나누지
     * 않는다. 클라이언트가 같은 행을 위해 디코더를 둘 유지하게 만드는 것보다, 누가 채우는지 여기
     * 적어 두고 필드 하나를 nullable로 두는 편이 낫다.
     */
    public record ScheduleCursorPageResponse(
            List<ScheduleSummaryResponse> content, String nextCursor, boolean hasNext, Long totalElements) {

        static ScheduleCursorPageResponse from(CursorPage<Schedule> page) {
            return from(page, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
        }

        static ScheduleCursorPageResponse from(
                CursorPage<Schedule> page,
                Map<UUID, OccurrenceOverrides> overrides,
                Map<UUID, SharingBadge> badges,
                Map<UUID, TogetherView> together,
                Map<UUID, List<CourseStopResponse>> courses,
                Map<UUID, TeamBadge> teams,
                Map<UUID, PersonalShiftResponse> shifts) {
            return new ScheduleCursorPageResponse(
                    page.content().stream()
                            .map(schedule -> ScheduleSummaryResponse.from(
                                            schedule,
                                            List.of(),
                                            ScheduleStepProgress.none(),
                                            hiddenOf(badges, schedule.id())
                                                    .applyTo(overrides.getOrDefault(
                                                            schedule.id(), OccurrenceOverrides.none())))
                                    .withSharing(SharingSummaryResponse.of(
                                            badges.get(schedule.id()), together.get(schedule.id())))
                                    .withCourseStops(courses.getOrDefault(schedule.id(), List.of()))
                                    .withTeam(ScheduleTeamResponse.of(teams.get(schedule.id())))
                                    .withShift(shifts.get(schedule.id())))
                            .toList(),
                    page.nextCursor(),
                    page.hasNext(),
                    page.totalElements().orElse(null));
        }
    }
}
