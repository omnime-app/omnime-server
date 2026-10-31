package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ListCourseStops;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.overtime.InMemoryShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.overtime.RecordShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.InMemoryTogetherLedger;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherChallenges;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherEvents;
import com.jaeychoi.omnime.domain.schedule.shift.CreateShiftSchedules;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategory;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDayKey;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeRef;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleBadges;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedulesInRange;
import com.jaeychoi.omnime.domain.schedule.usecase.SaveNewSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 개인 근무의 HTTP 계약 — 여러 날 만들기의 요청·응답·오류 코드, 일정 응답의 {@code shift}(주인 종류가 근무일 때만), 시간대 바꾸기
 * PATCH, 캘린더 동기화 제목의 약칭 떼기.
 */
class PersonalShiftControllerTest {

    private static final Instant NOW = Instant.parse("2026-10-31T03:00:00Z");
    private static final User ME = User.create("재용", ZoneId.of("Asia/Seoul"));
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID SHIFT_CATEGORY = UUID.randomUUID();
    private static final UUID PLAIN_CATEGORY = UUID.randomUUID();

    private final ShiftTypeRef day =
            new ShiftTypeRef(UUID.randomUUID(), "데이", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, "#2563EB");
    private final ShiftTypeRef night =
            new ShiftTypeRef(UUID.randomUUID(), "나이트", "N", LocalTime.of(23, 0), LocalTime.of(7, 0), 60, "#7C3AED");
    /** 근무 종류의 성격 — 비우면 근무에서 다른 성격으로 바꾼 것이다. */
    private final Set<UUID> shiftCategories = new HashSet<>(Set.of(SHIFT_CATEGORY));

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);

    private final ShiftTypes shiftTypes = new ShiftTypes() {
        @Override
        public Set<UUID> shiftCategoryIds(UUID userId) {
            return Set.copyOf(shiftCategories);
        }

        @Override
        public Optional<ShiftCategory> shiftCategory(UUID userId, UUID categoryId) {
            return shiftCategories.contains(categoryId)
                    ? Optional.of(new ShiftCategory(categoryId, "근무", List.of(day, night)))
                    : Optional.empty();
        }
    };
    private final ScheduleCategoryOwnership ownership = (userId, categoryId) -> {
        if (!ME.id().equals(userId) || !(SHIFT_CATEGORY.equals(categoryId) || PLAIN_CATEGORY.equals(categoryId))) {
            throw new CategoryNotFoundException(categoryId);
        }
    };

    private final UpdateSharedSchedule updateSharedSchedule = new UpdateSharedSchedule(
            access,
            schedules,
            new UpdateSchedule(schedules, ownership, ItineraryCategories.NONE, shiftTypes),
            members,
            CLOCK);

    private final InMemoryShiftOvertimes overtimes = new InMemoryShiftOvertimes(schedules);
    private final RecordShiftOvertime recordOvertime = new RecordShiftOvertime(schedules, overtimes, CLOCK);

    private final ScheduleController schedulesController = new ScheduleController(
            new CreateSchedule(schedules, ownership, ItineraryCategories.NONE, RecordScheduleEdit.none(), shiftTypes),
            new CreateSchedules(
                    schedules,
                    ownership,
                    ItineraryCategories.NONE,
                    new SaveNewSchedules(schedules, RecordScheduleEdit.none()),
                    shiftTypes),
            null,
            null,
            new ListSchedulesInRange(schedules),
            null,
            access,
            new ViewSchedule(access, schedules, members, new InMemoryShareLinks(schedules, members), CLOCK),
            updateSharedSchedule,
            null,
            null,
            null,
            new TogetherChallenges(
                    new InMemoryTogetherLedger(members), completions, members, schedules, TogetherEvents.none(), CLOCK),
            new ListScheduleCompletions(completions),
            null,
            null,
            new ListScheduleSteps(new InMemoryScheduleSteps(), new InMemoryScheduleStepChecks()),
            null,
            new ListCourseStops(new InMemoryCourseStops()),
            null,
            null,
            null,
            null,
            ItineraryCategories.NONE,
            shiftTypes,
            overtimes,
            new InterpretationProvenanceLookup(null, null),
            new ListScheduleOccurrences(schedules, overrides),
            new GetUserProfile(InMemoryUsers.with(ME)),
            new ScheduleNotes(userId -> 500),
            TeamScheduleBadges.none(),
            NoPeoplePhotos.create(),
            CLOCK,
            TestGuards.allowing(),
            TestLenses.none());

    private final ShiftScheduleController shiftController = new ShiftScheduleController(
            new CreateShiftSchedules(
                    ownership,
                    shiftTypes,
                    (typeIds, from, to) -> {
                        Set<ShiftDayKey> taken = new HashSet<>();
                        schedules.findAllByCategoryId(ME.id(), SHIFT_CATEGORY).forEach(schedule -> {
                            if (schedule.personalShift() != null
                                    && schedule.personalShift().typeId() != null) {
                                taken.add(new ShiftDayKey(
                                        schedule.personalShift().typeId(),
                                        schedule.personalShift().date()));
                            }
                        });
                        return taken;
                    },
                    new SaveNewSchedules(schedules, RecordScheduleEdit.none()),
                    new ShiftBatchLimit(62)),
            new ScheduleNotes(userId -> 500));

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(schedulesController, shiftController)
                .setCustomArgumentResolvers(new FixedAccessToken(ME.id(), NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private String body(String days) {
        return """
                {"timezone": "Asia/Seoul", "reminderMinutesBeforeList": [60], "days": [%s]}
                """
                .formatted(days);
    }

    private String dayOf(String date, ShiftTypeRef type) {
        return "{\"date\": \"%s\", \"shiftTypeId\": \"%s\"}".formatted(date, type.id());
    }

    private Schedule only(String date) {
        return schedules.findAllByCategoryId(ME.id(), SHIFT_CATEGORY).stream()
                .filter(schedule -> schedule.personalShift().date().toString().equals(date))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void createsShiftsAndSkipsTheSameShiftTypeOnTheSameDay() throws Exception {
        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(String.join(
                                ",",
                                dayOf("2026-11-03", night),
                                dayOf("2026-11-02", day),
                                dayOf("2026-11-09", day),
                                dayOf("2026-11-09", night),
                                dayOf("2026-11-09", day),
                                "{\"date\": \"2026-11-12\", \"shiftTypeId\": \"%s\", \"start\": \"22:00\", \"end\": \"06:00\"}"
                                        .formatted(night.id())))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created.length()").value(5))
                .andExpect(jsonPath("$.created[0].title").value("근무"))
                .andExpect(jsonPath("$.created[0].startAt").value("2026-11-02T07:00:00+09:00"))
                .andExpect(jsonPath("$.created[0].recurrence").value("NONE"))
                .andExpect(jsonPath("$.created[0].categoryId").value(SHIFT_CATEGORY.toString()))
                .andExpect(jsonPath("$.created[0].shift.typeId").value(day.id().toString()))
                .andExpect(jsonPath("$.created[0].shift.code").value("D"))
                .andExpect(jsonPath("$.created[0].shift.name").value("데이"))
                .andExpect(jsonPath("$.created[0].shift.color").value("#2563EB"))
                .andExpect(jsonPath("$.created[0].shift.breakMinutes").value(60))
                .andExpect(jsonPath("$.created[0].shift.overtime").doesNotExist())
                .andExpect(jsonPath("$.created[1].endAt").value("2026-11-04T07:00:00+09:00"))
                .andExpect(jsonPath("$.created[4].startAt").value("2026-11-12T22:00:00+09:00"))
                .andExpect(jsonPath("$.created[4].endAt").value("2026-11-13T06:00:00+09:00"))
                .andExpect(jsonPath("$.skipped.length()").value(1))
                .andExpect(jsonPath("$.skipped[0].date").value("2026-11-09"))
                .andExpect(jsonPath("$.skipped[0].shiftTypeId").value(day.id().toString()))
                .andExpect(jsonPath("$.skipped[0].code").value("D"))
                .andExpect(jsonPath("$.skipped[0].reason").value("ALREADY_EXISTS"));

        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(dayOf("2026-11-02", day))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created.length()").value(0))
                .andExpect(jsonPath("$.skipped[0].reason").value("ALREADY_EXISTS"));
        assertThat(schedules.findAllByCategoryId(ME.id(), SHIFT_CATEGORY)).hasSize(5);
    }

    @Test
    void answersEachRefusalWithItsCode() throws Exception {
        List<String> many = new ArrayList<>();
        for (int i = 1; i <= 63; i++) {
            many.add(dayOf("2026-11-01", day)
                    .replace(
                            "2026-11-01",
                            java.time.LocalDate.parse("2026-11-01").plusDays(i).toString()));
        }
        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(String.join(",", many))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHIFT_BATCH_LIMIT"))
                .andExpect(jsonPath("$.details[0].limit").value(62))
                .andExpect(jsonPath("$.message").value("한 번에 최대 62개까지 추가할 수 있어요."));

        ShiftTypeRef foreign =
                new ShiftTypeRef(UUID.randomUUID(), "남", "X", LocalTime.NOON, LocalTime.MIDNIGHT, 0, null);
        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(dayOf("2026-11-05", foreign))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHIFT_TYPE_NOT_FOUND"))
                .andExpect(jsonPath("$.details[0].date").value("2026-11-05"));

        mvc().perform(post("/v1/categories/{id}/shift-schedules", PLAIN_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(dayOf("2026-11-05", day))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_SHIFT"));

        mvc().perform(post("/v1/categories/{id}/shift-schedules", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(dayOf("2026-11-05", day))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));

        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("")))
                .andExpect(status().isBadRequest());
        assertThat(schedules.saved()).isEmpty();
    }

    @Test
    void showsTheShiftOnlyWhileTheOwnersCategoryIsAShiftCategory() throws Exception {
        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(dayOf("2026-11-03", night))))
                .andExpect(status().isCreated());
        Schedule shift = only("2026-11-03");

        mvc().perform(get("/v1/schedules/{id}", shift.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shift.code").value("N"))
                .andExpect(jsonPath("$.shift.breakMinutes").value(60));
        mvc().perform(get("/v1/schedules/range")
                        .param("from", "2026-11-01T00:00:00+09:00")
                        .param("to", "2026-12-01T00:00:00+09:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].shift.code").value("N"))
                .andExpect(jsonPath("$[0].shift.name").value("나이트"))
                .andExpect(jsonPath("$[0].shift.breakMinutes").value(60));

        shiftCategories.clear();

        mvc().perform(get("/v1/schedules/{id}", shift.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shift").doesNotExist());
        mvc().perform(get("/v1/schedules/range")
                        .param("from", "2026-11-01T00:00:00+09:00")
                        .param("to", "2026-12-01T00:00:00+09:00"))
                .andExpect(jsonPath("$[0].shift").doesNotExist());
    }

    @Test
    void carriesOnlyMyOwnOvertimeInsideTheShift() throws Exception {
        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(dayOf("2026-11-03", day))))
                .andExpect(status().isCreated());
        Schedule shift = only("2026-11-03");
        // 남이 남긴 줄(표에 있어도)은 실리지 않는다 — 남긴 사람 = 일정 주인 = 보는 사람인 줄만.
        overtimes.put(shift.id(), UUID.randomUUID(), new ShiftOvertime(30, ShiftOvertime.Side.BEFORE, "남의 것"), NOW);

        mvc().perform(get("/v1/schedules/{id}", shift.id()))
                .andExpect(jsonPath("$.shift.overtime").doesNotExist());

        recordOvertime.record(ME.id(), shift.id(), new ShiftOvertime(100, ShiftOvertime.Side.AFTER, null));

        mvc().perform(get("/v1/schedules/{id}", shift.id()))
                .andExpect(jsonPath("$.shift.overtime.minutes").value(100))
                .andExpect(jsonPath("$.shift.overtime.side").value("AFTER"))
                .andExpect(jsonPath("$.shift.overtime.note").doesNotExist());
        mvc().perform(get("/v1/schedules/range")
                        .param("from", "2026-11-01T00:00:00+09:00")
                        .param("to", "2026-12-01T00:00:00+09:00"))
                .andExpect(jsonPath("$[0].shift.overtime.minutes").value(100));
    }

    @Test
    void changesTheShiftTypeAndRecopiesTheValues() throws Exception {
        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(dayOf("2026-11-03", day))))
                .andExpect(status().isCreated());
        Schedule shift = only("2026-11-03");

        mvc().perform(patch("/v1/schedules/{id}", shift.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"title": "근무", "startAt": "2026-11-03T07:00:00+09:00", "endAt": "2026-11-03T15:00:00+09:00",
                                 "shiftTypeId": "%s"}
                                """
                                        .formatted(night.id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shift.typeId").value(night.id().toString()))
                .andExpect(jsonPath("$.shift.code").value("N"))
                .andExpect(jsonPath("$.shift.name").value("나이트"))
                .andExpect(jsonPath("$.startAt").value("2026-11-03T23:00:00+09:00"))
                .andExpect(jsonPath("$.endAt").value("2026-11-04T07:00:00+09:00"));

        mvc().perform(patch("/v1/schedules/{id}", shift.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recurrence\": \"WEEKLY\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHIFT_NO_RECURRENCE"));
    }

    @Test
    void takesTheCodeOffATitleReadBackFromTheExternalCalendar() throws Exception {
        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(dayOf("2026-11-03", night))))
                .andExpect(status().isCreated());
        Schedule shift = only("2026-11-03");

        mvc().perform(patch("/v1/schedules/{id}", shift.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"편의점 · N\", \"fromCalendarSync\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("편의점"));

        mvc().perform(patch("/v1/schedules/{id}", shift.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"야간 · N\"}"))
                .andExpect(status().isOk())
                // 사람이 저장한 제목은 그대로다.
                .andExpect(jsonPath("$.title").value("야간 · N"));
    }

    private static String meetingIn(UUID category) {
        return """
                {"title": "회의", "startAt": "2026-11-03T09:00:00+09:00", "endAt": "2026-11-03T10:00:00+09:00",
                 "timezone": "Asia/Seoul", "categoryId": "%s"}
                """
                .formatted(category);
    }

    @Test
    void refusesAPlainScheduleInAShiftCategoryAndKeepsTheShiftScheduleEndpoint() throws Exception {
        mvc().perform(post("/v1/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(meetingIn(SHIFT_CATEGORY)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHIFT_TYPE_REQUIRED"))
                .andExpect(jsonPath("$.message").value("근무 종류의 일정은 근무 시간대를 선택해야 저장할 수 있어요."));
        mvc().perform(post("/v1/schedules/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"schedules\": [%s, %s]}"
                                .formatted(meetingIn(PLAIN_CATEGORY), meetingIn(SHIFT_CATEGORY))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].schedule.categoryId").value(PLAIN_CATEGORY.toString()))
                .andExpect(jsonPath("$.results[1].schedule").doesNotExist())
                .andExpect(jsonPath("$.results[1].rejection")
                        .value("Shift category schedules need a shift type: " + SHIFT_CATEGORY));
        assertThat(schedules.findAllByCategoryId(ME.id(), SHIFT_CATEGORY)).isEmpty();

        mvc().perform(post("/v1/categories/{id}/shift-schedules", SHIFT_CATEGORY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(dayOf("2026-11-03", day))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created.length()").value(1));
    }

    @Test
    void movesIntoAShiftCategoryOnlyWithAShiftTypeAndAlwaysLetsItOut() throws Exception {
        mvc().perform(post("/v1/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(meetingIn(PLAIN_CATEGORY)))
                .andExpect(status().isCreated());
        Schedule plain = schedules.findAllByCategoryId(ME.id(), PLAIN_CATEGORY).getFirst();

        mvc().perform(patch("/v1/schedules/{id}", plain.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\": \"%s\"}".formatted(SHIFT_CATEGORY)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHIFT_TYPE_REQUIRED"));
        mvc().perform(patch("/v1/schedules/{id}", plain.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\": \"%s\", \"shiftTypeId\": \"%s\"}"
                                .formatted(SHIFT_CATEGORY, day.id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(SHIFT_CATEGORY.toString()))
                .andExpect(jsonPath("$.shift.code").value("D"));
        mvc().perform(patch("/v1/schedules/{id}", plain.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\": \"%s\"}".formatted(PLAIN_CATEGORY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(PLAIN_CATEGORY.toString()));
    }

    @Test
    void refusesEditingAScheduleInAShiftCategoryThatHasNoShiftType() throws Exception {
        Schedule typeless = schedules.save(Schedule.create(
                ME.id(),
                new NewSchedule(
                        "옛 근무",
                        null,
                        OffsetDateTime.parse("2026-11-03T09:00:00+09:00"),
                        OffsetDateTime.parse("2026-11-03T18:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        SHIFT_CATEGORY,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null,
                        ExternalCalendarLink.none(),
                        List.of())));

        mvc().perform(patch("/v1/schedules/{id}", typeless.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"주간 근무\", \"categoryId\": \"%s\"}".formatted(SHIFT_CATEGORY)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHIFT_TYPE_REQUIRED"));
        mvc().perform(patch("/v1/schedules/{id}", typeless.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\": \"%s\"}".formatted(PLAIN_CATEGORY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(PLAIN_CATEGORY.toString()));
    }
}
