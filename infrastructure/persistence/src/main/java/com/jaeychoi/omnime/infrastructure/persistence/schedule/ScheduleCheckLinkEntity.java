package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * 완료 체크({@code schedule_checks}) — 밀린 일 JPQL이 "아직 체크하지 않은 할 일"을 거르는 조건(NOT EXISTS)에만 쓰는 읽기 전용 모양이다(재설계
 * PR-E: 완료 기록과 사람마다 체크를 이 표 하나로). 쓰고 읽는 일은 {@code JdbcTogetherLedger}가 한다. 밀린 일은 할 일 종류만 보므로 줄이 하나라도
 * 있으면 해낸 것이다(함께하는 챌린지의 "모두 해냄" 셈은 닿지 않는다).
 */
@Entity
@Immutable
@Table(name = "schedule_checks")
@IdClass(ScheduleCheckLinkEntity.Key.class)
class ScheduleCheckLinkEntity {

    @Id
    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Id
    @Column(name = "occurred_on")
    private LocalDate occurredOn;

    @Id
    @Column(name = "user_id")
    private UUID userId;

    protected ScheduleCheckLinkEntity() {}

    record Key(UUID scheduleId, LocalDate occurredOn, UUID userId) implements Serializable {

        Key() {
            this(null, null, null);
        }
    }
}
