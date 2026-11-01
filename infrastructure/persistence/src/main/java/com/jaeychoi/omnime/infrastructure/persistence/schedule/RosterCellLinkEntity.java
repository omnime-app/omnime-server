package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * 게시본 칸({@code roster_cells}, 빠진 칸 포함)이 일정을 가리키는가 — JPQL이 "근무표 일정"을 거르는 데만 쓰는 읽기 전용 모양이다(재설계 PR-C: 일정의
 * {@code roster_id}를 지우고 이 한 줄로). 칸을 쓰는 일은 근무표 저장소({@code JdbcRosters})만 한다.
 */
@Entity
@Immutable
@Table(name = "roster_cells")
class RosterCellLinkEntity {

    @Id
    private UUID id;

    @Column(name = "schedule_id", insertable = false, updatable = false)
    private UUID scheduleId;

    @Column(name = "roster_id", insertable = false, updatable = false)
    private UUID rosterId;

    protected RosterCellLinkEntity() {}
}
