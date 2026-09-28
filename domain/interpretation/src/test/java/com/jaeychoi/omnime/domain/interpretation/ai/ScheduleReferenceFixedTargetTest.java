package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 정해 둔 대상({@code scheduleId})은 서버만 적는다. 모델의 답에 실려 와도 읽지 않는다 — 읽으면 모델(또는 입력에 섞인 글)이 남의
 * 일정 id를 적어 대상 찾기를 건너뛸 수 있다.
 */
class ScheduleReferenceFixedTargetTest {

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    @Test
    void neverReadsAFixedTargetFromTheModelsAnswer() throws Exception {
        ScheduleReference read = json.readValue(
                "{\"scope\":\"ONE\",\"query\":\"회의\",\"scheduleId\":\"" + UUID.randomUUID() + "\"}",
                ScheduleReference.class);

        assertThat(read.scheduleId()).isNull();
        assertThat(read.isFixed()).isFalse();
        assertThat(read.query()).isEqualTo("회의");
    }

    /** 정해 둔 대상은 찾을 말도 기간도 없이 대상을 가리킨다. 넓혀 다시 볼 때도 대상은 그대로다. */
    @Test
    void aFixedTargetDescribesItsTargetWithoutWordsOrDates() {
        UUID scheduleId = UUID.randomUUID();

        ScheduleReference fixed = ScheduleReference.fixed(scheduleId);

        assertThat(fixed.describesTarget()).isTrue();
        assertThat(fixed.pointsAtRecent()).isFalse();
        assertThat(fixed.widened(3).scheduleId()).isEqualTo(scheduleId);
    }
}
