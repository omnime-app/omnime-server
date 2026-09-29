package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import java.util.HashMap;
import java.util.Map;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;

/**
 * {@link EventFilter}를 {@code analytics_events} 별칭 하나에 거는 SQL 조각과 그 이름 붙은 파라미터.
 *
 * <p>최소 버전 비교는 앞머리의 숫자 부분만 떼어 자리마다 정수로 비교한다. 끝의 {@code .0}을 양쪽에서
 * 지우는 이유는 Postgres 배열 비교가 길이도 보기 때문이다 — 그대로 두면 {@code 1.4}가
 * {@code 1.4.0}보다 작다.
 */
record EventFilterClause(String sql, Map<String, Object> parameters) {

    static EventFilterClause of(EventFilter filter, String alias) {
        StringBuilder sql = new StringBuilder();
        Map<String, Object> parameters = new HashMap<>();
        filter.appVersion().ifPresent(version -> {
            sql.append(" AND ").append(alias).append(".app_version = :appVersion");
            parameters.put("appVersion", version);
        });
        filter.minAppVersion().ifPresent(version -> {
            sql.append(" AND string_to_array(regexp_replace(substring(")
                    .append(alias)
                    .append(".app_version from '^[0-9]+(?:\\.[0-9]+)*'), '(\\.0+)+$', ''), '.')::int[]")
                    .append(" >= string_to_array(regexp_replace(:minAppVersion, '(\\.0+)+$', ''), '.')::int[]");
            parameters.put("minAppVersion", version);
        });
        filter.deviceClass().ifPresent(deviceClass -> {
            sql.append(" AND ").append(alias).append(".device_class = :deviceClass");
            parameters.put("deviceClass", deviceClass);
        });
        if (filter.excludeTestUsers()) {
            sql.append(" AND NOT EXISTS (SELECT 1 FROM users tu WHERE tu.id = ")
                    .append(alias)
                    .append(".user_id AND tu.is_test)");
        }
        return new EventFilterClause(sql.toString(), Map.copyOf(parameters));
    }

    /** 이벤트가 아니라 사용자 id 열만 있는 표에 시험 계정 제외만 건다. 앱 버전은 그런 표에 없다. */
    static String excludingTestUsers(boolean excludeTestUsers, String userIdColumn) {
        return excludeTestUsers
                ? " AND NOT EXISTS (SELECT 1 FROM users tu WHERE tu.id = " + userIdColumn + " AND tu.is_test)"
                : "";
    }
}
