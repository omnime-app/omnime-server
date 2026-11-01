package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * 일정의 출처 곁 줄({@code schedule_origins}) — JPQL이 출처로 거르는 데(서버가 가져온 읽기 전용 일정 빼기, 해석으로 일정 찾기)만 쓰는 읽기 전용
 * 모양이다(재설계 PR-E: 일정의 {@code source}·{@code read_only}·{@code interpretation_id}를 지우고 이 줄로). 쓰고 묶어 읽는 일은
 * {@link ScheduleBaseSides}가 한다.
 */
@Entity
@Immutable
@Table(name = "schedule_origins")
class ScheduleOriginLinkEntity {

    @Id
    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Column(name = "kind", insertable = false, updatable = false)
    private String kind;

    @Column(name = "interpretation_id", insertable = false, updatable = false)
    private UUID interpretationId;

    protected ScheduleOriginLinkEntity() {}
}
