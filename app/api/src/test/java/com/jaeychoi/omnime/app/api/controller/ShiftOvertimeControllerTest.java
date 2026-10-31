package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.InMemoryShiftOvertimeAsks;
import com.jaeychoi.omnime.domain.schedule.overtime.InMemoryShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.overtime.RecordShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAnswer;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 연장 끝점의 HTTP 계약 — 남기기·고치기(PUT)·지우기(DELETE)·알림의 답(POST …/answer). 개인 근무는 주인, 모임 근무는 배정된 멤버만, 나머지는
 * 404. 값 범위는 400 {@code SHIFT_OVERTIME_INVALID}. 근무가 시작되기 전에도 남긴다(연장 예정).
 */
class ShiftOvertimeControllerTest {

    /** 근무(11월 3일 07:00~15:00 서울)가 시작되기 전. */
    private static final Instant NOW = Instant.parse("2026-11-02T12:00:00Z");

    private static final UUID ME = UUID.randomUUID();
    private static final UUID LEADER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryShiftOvertimes overtimes = new InMemoryShiftOvertimes(schedules);
    private final InMemoryShiftOvertimeAsks asks = new InMemoryShiftOvertimeAsks();
    private final RecordShiftOvertime record =
            new RecordShiftOvertime(schedules, overtimes, asks, Clock.fixed(NOW, ZoneOffset.UTC));

    private MockMvc as(UUID userId) {
        return MockMvcBuilders.standaloneSetup(new ShiftOvertimeController(record))
                .setCustomArgumentResolvers(new FixedAccessToken(userId, NOW))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private Schedule plain(UUID owner) {
        return Schedule.create(
                owner,
                new NewSchedule(
                        "근무",
                        null,
                        OffsetDateTime.parse("2026-11-03T07:00+09:00"),
                        OffsetDateTime.parse("2026-11-03T15:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null));
    }

    private Schedule personalShift(UUID owner) {
        Schedule schedule = plain(owner);
        return schedules.save(schedule.withPersonalShift(
                PersonalShift.copyOf(UUID.randomUUID(), "D", "데이", null, 60), schedule.startAt(), schedule.endAt()));
    }

    private Schedule teamShiftOf(UUID member) {
        return schedules.save(plain(member).asShiftOf(UUID.randomUUID()));
    }

    private ResultActions putOvertime(UUID userId, Schedule shift, String body) throws Exception {
        return as(userId)
                .perform(put("/v1/schedules/" + shift.id() + "/overtime")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions answer(UUID userId, Schedule shift, String body) throws Exception {
        return as(userId)
                .perform(post("/v1/schedules/" + shift.id() + "/overtime/answer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    /** 근무가 시작되기 전에 남긴 것은 연장 예정이다 — 같은 끝점, 따로 칸이 없다. */
    @Test
    void theOwnerRecordsAPlannedOvertimeBeforeThePersonalShiftStarts() throws Exception {
        Schedule shift = personalShift(ME);

        putOvertime(ME, shift, "{\"minutes\": 100, \"side\": \"AFTER\", \"note\": \" 재고 정리 \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minutes").value(100))
                .andExpect(jsonPath("$.side").value("AFTER"))
                .andExpect(jsonPath("$.note").value("재고 정리"));

        assertThat(record.mine(ME, shift.id())).contains(new ShiftOvertime(100, ShiftOvertime.Side.AFTER, "재고 정리"));
    }

    @Test
    void puttingAgainReplacesAndDeleteClears() throws Exception {
        Schedule shift = teamShiftOf(ME);
        putOvertime(ME, shift, "{\"minutes\": 120, \"side\": \"AFTER\"}").andExpect(status().isOk());

        putOvertime(ME, shift, "{\"minutes\": 30, \"side\": \"BEFORE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.side").value("BEFORE"))
                .andExpect(jsonPath("$.note").doesNotExist());
        assertThat(overtimes.size()).isEqualTo(1);

        as(ME).perform(delete("/v1/schedules/" + shift.id() + "/overtime")).andExpect(status().isNoContent());
        as(ME).perform(delete("/v1/schedules/" + shift.id() + "/overtime")).andExpect(status().isNoContent());
        assertThat(overtimes.size()).isZero();
    }

    /** 모임 근무는 배정된 멤버만 — 모임장·다른 멤버는 없는 일정과 같다(404). 개인 근무도 주인만. */
    @Test
    void onlyTheShiftsOwnPersonReachesIt() throws Exception {
        Schedule teamShift = teamShiftOf(ME);
        Schedule mine = personalShift(ME);
        String body = "{\"minutes\": 60, \"side\": \"AFTER\"}";

        putOvertime(LEADER, teamShift, body).andExpect(status().isNotFound());
        putOvertime(OTHER, teamShift, body).andExpect(status().isNotFound());
        putOvertime(OTHER, mine, body).andExpect(status().isNotFound());
        as(LEADER)
                .perform(delete("/v1/schedules/" + teamShift.id() + "/overtime"))
                .andExpect(status().isNotFound());
        answer(LEADER, teamShift, "{\"answer\": \"NONE\"}").andExpect(status().isNotFound());
        assertThat(overtimes.size()).isZero();
        assertThat(asks.rowOf(teamShift.id(), LEADER)).isNull();
    }

    @Test
    void aPlainScheduleIsNotAShift() throws Exception {
        Schedule dentist = schedules.save(plain(ME));

        putOvertime(ME, dentist, "{\"minutes\": 60, \"side\": \"AFTER\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_A_SHIFT"))
                .andExpect(jsonPath("$.message").value("근무에만 연장을 기록할 수 있어요."));
    }

    @Test
    void lengthSideAndNoteAreChecked() throws Exception {
        Schedule shift = personalShift(ME);

        for (String body : List.of(
                "{\"minutes\": 0, \"side\": \"AFTER\"}",
                "{\"minutes\": 721, \"side\": \"AFTER\"}",
                "{\"side\": \"AFTER\"}",
                "{\"minutes\": 60}",
                "{\"minutes\": 60, \"side\": \"AFTER\", \"note\": \"" + "가".repeat(201) + "\"}")) {
            putOvertime(ME, shift, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("SHIFT_OVERTIME_INVALID"));
        }
        putOvertime(ME, shift, "{\"minutes\": 60, \"side\": \"DURING\"}").andExpect(status().isBadRequest());
        putOvertime(ME, shift, "{\"minutes\": 720, \"side\": \"AFTER\", \"note\": \"" + "가".repeat(200) + "\"}")
                .andExpect(status().isOk());
        putOvertime(ME, shift, "{\"minutes\": 1, \"side\": \"BEFORE\"}").andExpect(status().isOk());
    }

    /** [안 했어요] — 앱을 열지 않고 204. 그 뒤로 이 근무에는 다시 묻지 않는다(줄이 남는다). */
    @Test
    void answeringNoneFromTheNotice() throws Exception {
        Schedule shift = teamShiftOf(ME);

        answer(ME, shift, "{\"answer\": \"NONE\"}").andExpect(status().isNoContent());
        answer(ME, shift, "{\"answer\": \"NONE\"}").andExpect(status().isNoContent());

        assertThat(asks.rowOf(shift.id(), ME).answer()).isEqualTo(ShiftOvertimeAnswer.NONE);
    }

    /** [예정대로 기록] — 알림이 보여 준 예정 길이를 보내고, 그사이 바뀌었으면 409. */
    @Test
    void answeringAsPlannedFromTheNotice() throws Exception {
        Schedule shift = personalShift(ME);
        putOvertime(ME, shift, "{\"minutes\": 120, \"side\": \"AFTER\"}").andExpect(status().isOk());

        answer(ME, shift, "{\"answer\": \"AS_PLANNED\", \"plannedMinutes\": 90}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHIFT_OVERTIME_PLAN_CHANGED"))
                .andExpect(jsonPath("$.message").value("연장 예정이 변경됐어요. 다시 확인해 주세요."));
        answer(ME, shift, "{\"answer\": \"AS_PLANNED\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHIFT_OVERTIME_INVALID"));
        answer(ME, shift, "{}").andExpect(status().isBadRequest());

        answer(ME, shift, "{\"answer\": \"AS_PLANNED\", \"plannedMinutes\": 120}")
                .andExpect(status().isNoContent());

        assertThat(asks.rowOf(shift.id(), ME).answer()).isEqualTo(ShiftOvertimeAnswer.AS_PLANNED);
        assertThat(record.mine(ME, shift.id())).contains(new ShiftOvertime(120, ShiftOvertime.Side.AFTER, null));
    }
}
