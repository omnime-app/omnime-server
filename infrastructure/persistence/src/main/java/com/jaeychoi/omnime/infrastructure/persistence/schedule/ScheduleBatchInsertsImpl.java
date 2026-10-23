package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.PreparedStatement;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.hibernate.Session;

/**
 * 캘린더 동기화의 묶음 만들기가 쓴다(200개씩).
 *
 * <p><b>JDBC 묶음 크기는 이 쓰기 동안만 켠다.</b> 서버 전체 설정({@code hibernate.jdbc.batch_size})으로 켜면 다른 저장 경로의
 * 내보내는 시점과 순서까지 바뀐다. 그리고 한 건 저장({@code JpaScheduleRepository#save})은 있는 행인지 읽은 뒤 곧바로 내보내
 * 켜 두어도 묶이지 않는다 — 여기서는 {@code persist}만 쌓고 한 번에 내보낸다. id는 애플리케이션이 만든 UUIDv7이라 넣을 때 DB에
 * 물어볼 것이 없어 묶음이 깨지지 않는다.
 *
 * <p>알림은 엔티티로 넣지 않는다({@link ScheduleReminderEntity}는 읽기 전용). 한 건 저장이 쓰는 조건부 INSERT와 같은 문장을
 * 같은 커넥션에서 묶어 보낸다.
 */
class ScheduleBatchInsertsImpl implements ScheduleBatchInserts {

    private static final String INSERT_REMINDER =
            """
            INSERT INTO schedule_reminders (id, schedule_id, minutes_before)
            VALUES (?, ?, ?)
            ON CONFLICT (schedule_id, minutes_before) DO NOTHING
            """;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public void persistAll(List<ScheduleEntity> entities) {
        if (entities.isEmpty()) {
            return;
        }
        Session session = entityManager.unwrap(Session.class);
        Integer previous = session.getJdbcBatchSize();
        session.setJdbcBatchSize(entities.size());
        try {
            entities.forEach(entityManager::persist);
            entityManager.flush();
        } finally {
            session.setJdbcBatchSize(previous);
        }
    }

    @Override
    public void insertReminders(List<ReminderRow> rows) {
        if (rows.isEmpty()) {
            return;
        }
        entityManager.unwrap(Session.class).doWork(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(INSERT_REMINDER)) {
                for (ReminderRow row : rows) {
                    statement.setObject(1, row.id());
                    statement.setObject(2, row.scheduleId());
                    statement.setInt(3, row.minutesBefore());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
        });
    }
}
