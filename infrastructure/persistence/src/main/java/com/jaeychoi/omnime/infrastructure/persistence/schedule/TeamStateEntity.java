package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * 모임의 상태 칸 셋 — JPQL이 숨은 모임(삭제 대기 · 지움 · 운영자 숨김)의 일정을 거르는 데만 쓰는 읽기 전용 모양이다
 * ({@code VisibleTeams.hidesSchedules}와 같은 조건, 재설계 PR-D). 모임을 읽고 쓰는 일은 모임 저장소({@code JdbcTeams})가 한다.
 */
@Entity
@Immutable
@Table(name = "teams")
class TeamStateEntity {

    @Id
    private UUID id;

    @Column(name = "status", insertable = false, updatable = false)
    private String status;

    @Column(name = "deleted_at", insertable = false, updatable = false)
    private OffsetDateTime deletedAt;

    @Column(name = "moderated_hidden_at", insertable = false, updatable = false)
    private OffsetDateTime moderatedHiddenAt;

    protected TeamStateEntity() {}
}
