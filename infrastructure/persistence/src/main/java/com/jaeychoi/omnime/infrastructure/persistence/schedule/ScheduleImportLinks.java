package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;

/**
 * 서버가 바깥 캘린더(네이버 예약 등)에서 가져온 일정과 그 원본 이벤트의 이음을 {@code calendar_event_links}(서버 연결의 이어진
 * 행)에 읽고 쓴다. 일정 저장과 같은 트랜잭션에서 저장소가 부른다 — 원본은 일정 행의 칸이 아니다(출처 칸은 메신저 전용).
 *
 * <p>동기화는 한 회차를 마칠 때 대응표를 한꺼번에 적는다({@code CalendarSyncLinkRepository#upsertAll}). 일정을 만들 때 이음을 먼저
 * 적어 두는 것은, 그 사이에 멈춘 동기화가 남긴 일정을 다음 회차가 알아보게 하려는 것이다 — 이음이 없으면 같은 예약을 한 벌 더
 * 만들고, 읽기 전용이라 사용자는 그것을 지울 수도 없다. 끝에 적는 대응표는 같은 행({@code (connection_id, external_event_id)})에
 * 버전을 얹는다.
 */
interface ScheduleImportLinks {

    /**
     * 갓 만든 가져온 일정을 원본 이벤트와 잇는다. 그 사람·제공자의 서버 연결이 없으면(끊는 도중 돌던 동기화) 적지 않는다 — 그
     * 일정은 이음 없는 읽기 전용 일정으로 남고, 끊기의 정리({@link #findImportedScheduleIds})가 지운다.
     */
    void linkImported(UUID scheduleId, UUID userId, ScheduleOrigin origin);

    /** 그 사람·제공자의 서버 연결에서 이 원본 이벤트와 이어진 살아 있는 일정. */
    Optional<UUID> findImportedScheduleId(UUID userId, String provider, String externalEventId);

    /**
     * 연결을 끊을 때 지울 살아 있는 일정 — 그 제공자의 서버 연결과 이어진 것, 그리고 어느 서버 연결과도 이어지지 않은 읽기 전용
     * 일정(연결을 먼저 지워 이음이 함께 사라졌거나, 이음을 적지 못한 것). 뒤의 것은 따라갈 원본이 없어 고칠 수도 지울 수도 없는
     * 일정이다.
     */
    List<UUID> findImportedScheduleIds(UUID userId, String provider);
}
