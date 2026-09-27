package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

import org.junit.jupiter.api.Test;

/**
 * 메모에 상한이 없으면 <b>프롬프트에도 상한이 없다.</b> 이 글은 하위 작업으로 나눠 달라는 요청에서
 * 그대로 모델에게 가므로, 얼마가 들어갈지 말할 수 없으면 비용도 모델이 뒷부분을 흘리는지도 가늠할 수 없다.
 *
 * <p>제목·장소는 처음부터 막혀 있었는데 메모만 비어 있었다.
 */
class ScheduleDescriptionLimitTest {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void refusesANoteLongerThanTheLimit() {
        String tooLong = "가".repeat(ScheduleController.MAX_DESCRIPTION + 1);

        assertThat(violationsOfCreate(tooLong)).isNotEmpty();
        assertThat(violationsOfUpdate(tooLong)).isNotEmpty();
    }

    @Test
    void acceptsANoteExactlyAtTheLimit() {
        String atLimit = "가".repeat(ScheduleController.MAX_DESCRIPTION);

        assertThat(violationsOfCreate(atLimit)).isEmpty();
        assertThat(violationsOfUpdate(atLimit)).isEmpty();
    }

    /** 메모는 없어도 된다. 상한을 두면서 필수로 만들면 메모 없는 일정을 못 만든다. */
    @Test
    void stillAllowsNoNoteAtAll() {
        assertThat(violationsOfCreate(null)).isEmpty();
        assertThat(violationsOfUpdate(null)).isEmpty();
    }

    private Set<ConstraintViolation<ScheduleController.CreateScheduleRequest>> violationsOfCreate(String description) {
        ScheduleController.CreateScheduleRequest request = new ScheduleController.CreateScheduleRequest(
                "제안서 내기",
                description,
                OffsetDateTime.now(),
                null,
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                null,
                null,
                List.of(),
                null,
                List.of(),
                null,
                null,
                null);
        return VALIDATOR.validateProperty(request, "description");
    }

    private Set<ConstraintViolation<ScheduleController.UpdateScheduleRequest>> violationsOfUpdate(String description) {
        ScheduleController.UpdateScheduleRequest request = new ScheduleController.UpdateScheduleRequest(
                "제안서 내기",
                description,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                List.of(),
                null,
                List.of(),
                null,
                List.of(),
                null,
                false,
                null,
                null,
                false,
                null);
        return VALIDATOR.validateProperty(request, "description");
    }
}
