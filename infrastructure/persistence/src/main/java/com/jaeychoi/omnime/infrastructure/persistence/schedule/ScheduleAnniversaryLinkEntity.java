package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * 기념일 곁 줄({@code schedule_anniversaries}) — 달력 JPQL이 "처음 해를 적은 매년 기념일"·"며칠째 기념일"을 데려오는 조건(EXISTS)에만 쓰는 읽기
 * 전용 모양이다(재설계 PR-E: 일정의 {@code anniversary_since_year}·{@code milestone_days}를 이 줄로). 쓰고 묶어 읽는 일은
 * {@link ScheduleBaseSides}가 한다.
 */
@Entity
@Immutable
@Table(name = "schedule_anniversaries")
class ScheduleAnniversaryLinkEntity {

    @Id
    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Column(name = "since_year", insertable = false, updatable = false)
    private Integer sinceYear;

    @Column(name = "milestone_days", insertable = false, updatable = false)
    private String milestoneDays;

    protected ScheduleAnniversaryLinkEntity() {}
}
