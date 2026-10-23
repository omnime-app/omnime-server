package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.List;
import java.util.UUID;

/** 새 일정을 묶어 넣는 쓰기. 부르는 쪽의 트랜잭션 안에서만 부른다. 구현은 {@link ScheduleBatchInsertsImpl}. */
interface ScheduleBatchInserts {

    /** 새 일정 행들을 JDBC 묶음 하나로 넣는다. 있는 행을 읽어 보지 않는다 — 모두 새 행이어야 한다. */
    void persistAll(List<ScheduleEntity> entities);

    /** 알림 행들을 JDBC 묶음 하나로 넣는다. 같은 (일정, 몇 분 전)이 이미 있으면 건너뛴다. */
    void insertReminders(List<ReminderRow> rows);

    record ReminderRow(UUID id, UUID scheduleId, int minutesBefore) {}
}
