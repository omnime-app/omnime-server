package com.jaeychoi.omnime.infrastructure.persistence.analytics;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;

import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.analytics.AnalyticsEvent;
import com.jaeychoi.omnime.domain.analytics.AnalyticsEventRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 이벤트는 넣기만 하고 다시 읽지 않는다. 그래서 JPA가 아니라 {@link JdbcTemplate}이다 — 엔티티로
 * 실어 나를 것이 없고, 영속성 컨텍스트는 한 배치에 쉰 건이 들어오는 자리에서 비용만 된다.
 *
 * <p><b>중복은 예외가 아니라 예상된 입력이다.</b> 클라이언트는 전송이 실패하면 같은 배치를 다시
 * 보내므로 같은 {@code client_event_id}가 두 번 온다. {@code ON CONFLICT DO NOTHING}이 그것을 접고,
 * 접힌 줄은 갱신 건수 0으로 돌아온다 — 새로 저장된 수를 세는 자리가 그것이다.
 *
 * <p>배치로 보내는 이유는 왕복 때문이 아니라 <b>부분 실패를 만들지 않기 위해서다.</b> 한 건씩 넣다가
 * 가운데에서 죽으면 앞의 것만 남고, 클라이언트는 배치 전체를 다시 보내므로 그 절반이 또 접힌다 —
 * 결과는 같지만 그 사이의 상태를 설명할 수 없게 된다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAnalyticsEventRepository implements AnalyticsEventRepository {

    private static final String INSERT =
            """
            INSERT INTO analytics_events (
                id, client_event_id, user_id, name, occurred_at,
                anonymous_id, session_id, props, app_version, os_version, locale, timezone,
                app_build, device_class)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (client_event_id) DO NOTHING
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    @Override
    public int saveNew(List<AnalyticsEvent> events) {
        if (events == null || events.isEmpty()) {
            return 0;
        }
        int[] applied = jdbc.batchUpdate(INSERT, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement statement, int index) throws SQLException {
                bind(statement, events.get(index));
            }

            @Override
            public int getBatchSize() {
                return events.size();
            }
        });
        int stored = 0;
        for (int rows : applied) {
            // 드라이버가 건수를 세지 못했다고 답하는 경우(SUCCESS_NO_INFO)가 있다. 그때는 접힌 것과
            // 새로 넣은 것을 가릴 수 없으므로 넣은 것으로 센다 — 이 숫자는 응답에 실리지 않고
            // 운영 로그에만 남으므로, 모르는 것을 0으로 적어 "아무것도 안 들어갔다"로 읽히는 편이 나쁘다.
            stored += rows == PreparedStatement.SUCCESS_NO_INFO ? 1 : Math.max(rows, 0);
        }
        return stored;
    }

    private void bind(PreparedStatement statement, AnalyticsEvent event) throws SQLException {
        statement.setObject(1, event.id());
        statement.setObject(2, event.clientEventId());
        statement.setObject(3, event.userId());
        statement.setString(4, event.name());
        statement.setTimestamp(5, Timestamp.from(event.occurredAt()));
        statement.setString(6, event.anonymousId());
        setNullableUuid(statement, 7, event);
        statement.setString(8, propsAsJson(event));
        statement.setString(9, event.client().appVersion());
        statement.setString(10, event.client().osVersion());
        statement.setString(11, event.client().locale());
        statement.setString(12, event.client().timezone());
        statement.setString(13, event.client().appBuild());
        statement.setString(14, event.client().deviceClass());
    }

    private static void setNullableUuid(PreparedStatement statement, int index, AnalyticsEvent event)
            throws SQLException {
        if (event.sessionId() == null) {
            statement.setNull(index, Types.OTHER);
        } else {
            statement.setObject(index, event.sessionId());
        }
    }

    /**
     * 속성을 적지 못해도 이벤트는 남긴다. 무엇을 눌렀는지가 이 행의 본체이고 속성은 그 곁이라,
     * 곁 때문에 본체를 버리면 퍼널의 단계 수부터 틀어진다.
     */
    private String propsAsJson(AnalyticsEvent event) {
        try {
            return json.writeValueAsString(event.props().values());
        } catch (JsonProcessingException notSerializable) {
            return "{}";
        }
    }
}
