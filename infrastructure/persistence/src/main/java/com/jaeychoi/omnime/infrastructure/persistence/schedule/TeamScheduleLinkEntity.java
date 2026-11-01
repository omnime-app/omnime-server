package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * 모임 일정의 모임 곁 줄({@code team_schedules}) — JPQL이 "숨은 모임의 일정"을 거르는 데만 쓰는 읽기 전용 모양이다(재설계 PR-D: 일정의
 * {@code team_hidden_at}을 지우고 모임 상태 조인으로). 쓰는 일은 모임 일정 기록({@code JdbcTeamScheduleRecords})만 한다.
 */
@Entity
@Immutable
@Table(name = "team_schedules")
class TeamScheduleLinkEntity {

    @Id
    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Column(name = "team_id", insertable = false, updatable = false)
    private UUID teamId;

    protected TeamScheduleLinkEntity() {}
}
