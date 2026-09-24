package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.appversion.InvalidAppVersionPolicyException;
import com.jaeychoi.omnime.domain.category.InvalidChallengeRecurrenceException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.notification.InvalidDeviceTokenException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidAnniversarySinceYearException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidMilestoneDaysException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidRecurrenceWeekdaysException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleColorException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleStepTitleTooLongException;
import com.jaeychoi.omnime.domain.schedule.exception.TooManyScheduleStepsException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidAccessTokenSubjectException;

/**
 * 바인딩·검증 실패는 핸들러가 없으면 Spring 기본 오류 본문으로 나간다. 클라이언트는
 * {@link ApiExceptionHandler.ErrorResponse} 하나만 디코딩하므로 그 형태를 고정한다.
 */
class ApiExceptionHandlerTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new BindingProbeController())
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void aMissingRequiredQueryParameterIsAnErrorResponseWith400() throws Exception {
        mockMvc.perform(get("/probe/range").param("from", "2026-04-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.message").value("Missing required request parameter: to"));
    }

    @Test
    void aQueryParameterOfTheWrongTypeIsAnErrorResponseWith400() throws Exception {
        mockMvc.perform(get("/probe/range").param("from", "어제").param("to", "2026-05-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid request parameter: from"));
    }

    @Test
    void anInvalidRequestBodyIsAnErrorResponseWith400() throws Exception {
        mockMvc.perform(post("/probe").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid request body: title"));
    }

    @Test
    void anUnparseableRequestBodyIsAnErrorResponseWith400() throws Exception {
        mockMvc.perform(post("/probe").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Malformed request body"));
    }

    /**
     * 없는 카테고리를 가리킨 일정 생성, 없는 일정을 가리킨 캘린더 링크, 탈퇴한 사용자의 기기 토큰이
     * 모두 이 모양으로 올라온다. 가리킨 행이 없다는 뜻이므로 그 자원을 직접 조회한 것과 같은 404다.
     */
    @Test
    void aForeignKeyViolationIsAnErrorResponseWith404() throws Exception {
        mockMvc.perform(get("/probe/foreign-key-violation"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("A resource this request refers to does not exist"));
    }

    /**
     * 같은 일정의 알림을 동시에 고치거나 알림 설정을 처음으로 동시에 쓰면 유니크 제약이 둘 중 하나를
     * 튕긴다. 요청은 멀쩡했고 다시 보내면 통과하므로 409다.
     */
    @Test
    void aUniqueConstraintViolationIsAnErrorResponseWith409() throws Exception {
        mockMvc.perform(get("/probe/unique-violation"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("The request conflicts with the current state"));
    }

    /** SQLSTATE를 읽을 수 없어도 500으로 되돌아가지 않는다. 분류하지 못한 제약 위반은 충돌로 답한다. */
    @Test
    void aConstraintViolationWithNoSqlStateIsStillAnErrorResponseWith409() throws Exception {
        mockMvc.perform(get("/probe/opaque-integrity-violation"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The request conflicts with the current state"));
    }

    /** 같은 일정을 동시에 지우거나, 지우는 요청과 고치는 요청이 겹쳤을 때. */
    @Test
    void losingARaceAgainstAConcurrentWriteIsAnErrorResponseWith409() throws Exception {
        mockMvc.perform(get("/probe/lost-race"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("The resource was changed by another request"));
    }

    /**
     * <b>본문에 클래스 이름도 SQL 조각도 실리지 않아야 한다.</b> 데이터 접근 예외의 메시지는 엔티티
     * 클래스 이름과 부딪힌 값을 그대로 인용하므로, 그것을 그대로 내보내면 응답이 우리 스키마를 설명하는
     * 문서가 된다.
     */
    @Test
    void neitherClassNamesNorSqlLeakIntoTheResponseBody() throws Exception {
        for (String path :
                new String[] {"/probe/foreign-key-violation", "/probe/unique-violation", "/probe/lost-race"}) {
            String body = mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString();

            assertThat(body)
                    .as(path)
                    .doesNotContain("Exception")
                    .doesNotContain("com.jaeychoi")
                    .doesNotContain("schedules_category_id_fkey")
                    .doesNotContain("insert");
        }
    }

    /**
     * 액세스 토큰의 {@code sub}이 UUID가 아니다. 어긋난 것은 우리 상태가 아니라 제시된 자격 증명이므로
     * 500이 아니라 401이고, 사유는 로그에만 남는다.
     */
    @Test
    void anAccessTokenWhoseSubjectIsNotAUserIdIsAnErrorResponseWith401() throws Exception {
        mockMvc.perform(get("/probe/bad-subject"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    /**
     * 이미 결정된 제안에 온 두 번째 결정. 대상을 정하지 못한 제안도 같은 409라 <b>코드로만 가를 수 있다</b> —
     * 앱은 이 코드를 보면 오류를 띄우지 않고 카드를 목록에서 뺀다.
     */
    @Test
    void aProposalResolvedElsewhereIsA409WithItsOwnCode() throws Exception {
        mockMvc.perform(get("/probe/proposal-already-resolved"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("PROPOSAL_ALREADY_RESOLVED"));
    }

    /** 콘솔은 이 코드로 가려 제 문구를 쓴다. 서버의 영어 메시지를 그대로 띄우지 않는다. */
    @Test
    void anInvalidAppVersionPolicyIsA400WithItsOwnCode() throws Exception {
        mockMvc.perform(get("/probe/invalid-app-version"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_APP_VERSION_POLICY"));
    }

    /**
     * 하위 작업 한도. AI가 나눈 줄을 받아들이는 수락도 이것으로 끝나, 다른 422와 <b>코드로 갈라야</b> 앱이
     * "몇 줄 지운 뒤 다시"를 띄운다. 처리기가 없던 때는 500으로 나갔다.
     */
    @Test
    void tooManyStepsIsA422WithItsOwnCode() throws Exception {
        mockMvc.perform(get("/probe/too-many-steps"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TOO_MANY_SCHEDULE_STEPS"));
    }

    @Test
    void aStepTitleOverTheLimitIsA400() throws Exception {
        mockMvc.perform(get("/probe/step-title-too-long"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    /**
     * 도메인이 제대로 거절했는데 처리기가 없어 500으로 나가던 것들(2026-09-23 경계값 시험). 입력이 틀린 것이라 400이다.
     */
    @Test
    void rejectedScheduleAndDeviceInputsAre400() throws Exception {
        for (String probe : List.of(
                "weekdays", "milestones", "since-year", "schedule-color", "challenge-recurrence", "device-token")) {
            mockMvc.perform(get("/probe/invalid/" + probe))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }
    }

    @RestController
    static class BindingProbeController {

        @GetMapping("/probe/range")
        String range(@RequestParam OffsetDateTime from, @RequestParam OffsetDateTime to) {
            return from + "/" + to;
        }

        @PostMapping("/probe")
        String create(@Valid @RequestBody ProbeRequest request) {
            return request.title();
        }

        /**
         * Spring이 번역해 컨트롤러 밖으로 올려 보내는 모양 그대로다 — 드라이버의 {@link SQLException}이
         * 사슬 안에 있고 그 SQLSTATE만이 외래 키와 유니크를 가른다.
         */
        @GetMapping("/probe/foreign-key-violation")
        String foreignKeyViolation() {
            throw new DataIntegrityViolationException(
                    "could not execute statement [ERROR: insert or update on table \"schedules\" violates foreign key"
                            + " constraint \"schedules_category_id_fkey\"]",
                    new SQLException("violates foreign key constraint", "23503"));
        }

        @GetMapping("/probe/unique-violation")
        String uniqueViolation() {
            throw new DataIntegrityViolationException(
                    "could not execute statement [ERROR: duplicate key value violates unique constraint"
                            + " \"schedule_reminders_schedule_id_minutes_before_key\"]",
                    new SQLException("duplicate key value", "23505"));
        }

        @GetMapping("/probe/opaque-integrity-violation")
        String opaqueIntegrityViolation() {
            throw new DataIntegrityViolationException("the driver said nothing we can classify");
        }

        @GetMapping("/probe/lost-race")
        String lostRace() {
            throw new OptimisticLockingFailureException("Row was updated or deleted by another transaction"
                    + " (com.jaeychoi.omnime.infrastructure.persistence.schedule.ScheduleEntity#1)");
        }

        @GetMapping("/probe/proposal-already-resolved")
        String proposalAlreadyResolved() {
            throw new ScheduleProposalAlreadyResolvedException(UUID.randomUUID());
        }

        @GetMapping("/probe/invalid/{kind}")
        String invalid(@PathVariable String kind) {
            throw switch (kind) {
                case "weekdays" -> new InvalidRecurrenceWeekdaysException(List.of(0, 8));
                case "milestones" -> new InvalidMilestoneDaysException(List.of(-5));
                case "since-year" -> new InvalidAnniversarySinceYearException(3000);
                case "schedule-color" -> new InvalidScheduleColorException("rainbow");
                case "challenge-recurrence" -> new InvalidChallengeRecurrenceException("HOURLY");
                default -> new InvalidDeviceTokenException("token is longer than 512 characters");
            };
        }

        @GetMapping("/probe/too-many-steps")
        String tooManySteps() {
            throw new TooManyScheduleStepsException(10);
        }

        @GetMapping("/probe/step-title-too-long")
        String stepTitleTooLong() {
            throw new ScheduleStepTitleTooLongException(40);
        }

        @GetMapping("/probe/invalid-app-version")
        String invalidAppVersion() {
            throw new InvalidAppVersionPolicyException("ios", "minimum above latest");
        }

        @GetMapping("/probe/bad-subject")
        String badSubject() {
            throw new InvalidAccessTokenSubjectException(
                    "Access token subject is not a user id", new IllegalArgumentException("Invalid UUID string"));
        }
    }

    record ProbeRequest(@NotBlank String title) {}
}
