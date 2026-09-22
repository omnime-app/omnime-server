package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * 하위 작업 한 줄.
 *
 *
 * <p>이 표를 첫 대상으로 고른 까닭은 <b>제목이 어떤 질의에도 닿지 않기</b> 때문이다 — 조회는
 * {@code scheduleId}로, 수정은 {@code doneAt}으로만 한다. 검색을 다시 짜야 하는 {@code schedules}와
 * 달리 여기서는 옮기는 절차 자체만 확인하면 된다.
 */
@Entity
@Table(name = "schedule_steps")
class ScheduleStepEntity {

    @Id
    private UUID id;

    @Column(name = "schedule_id", nullable = false)
    private UUID scheduleId;

    /**
     * 잠근 제목. <b>평문 칸은 없다</b> — 옮기기가 끝나 지웠다.
     *
     * <p>타입이 {@code String}이 아니라 {@link SealedText}인 것은 <b>여기에 질의를 걸 수 없게</b>
     * 하려는 것이다. 같은 글도 잠글 때마다 암호문이 달라 {@code LIKE}는 물론 {@code =}도 맞지 않는데,
     * {@code String}으로 두면 그런 질의가 에러 없이 조용히 0건을 돌려준다.
     */
    @Convert(converter = SealedTextConverter.class)
    @Column(name = "title_enc")
    private SealedText titleEnc;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "done_at")
    private OffsetDateTime doneAt;

    protected ScheduleStepEntity() {}

    private ScheduleStepEntity(UUID id, UUID scheduleId, String title, int sortOrder, OffsetDateTime doneAt) {
        this.id = id;
        this.scheduleId = scheduleId;
        this.titleEnc = SealedText.of(title);
        this.sortOrder = sortOrder;
        this.doneAt = doneAt;
    }

    static ScheduleStepEntity from(UUID scheduleId, ScheduleStep step) {
        return new ScheduleStepEntity(step.id(), scheduleId, step.title(), step.sortOrder(), step.doneAt());
    }

    ScheduleStep toDomain() {
        return new ScheduleStep(id, SealedText.textOf(titleEnc), sortOrder, doneAt);
    }
}
