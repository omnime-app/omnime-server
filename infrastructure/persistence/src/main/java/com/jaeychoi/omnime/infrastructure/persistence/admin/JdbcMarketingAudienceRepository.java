package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.sql.Date;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.marketing.MarketingAudienceRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 광고성 푸시의 후보. 살아 있고({@code deleted_at IS NULL}), APNs 기기가 있고, 시험 계정 여부가 맞는 사람이다.
 *
 * <p><b>수신 동의 조건으로 미리 좁힌다.</b> 판정은 발송과 같은 정책이 사람마다 다시 하지만, 동의하지 않은 사람까지
 * 넘기면 그 판정이 전원에게 한 번씩 돈다. 좁히기는 정책과 같은 칸(마스터 스위치·동의 시각·마케팅 푸시)을 같은 뜻으로
 * 읽는다 — 설정 행이 없는 사람은 동의한 적이 없으므로 들어오지 않는다. 좁히기가 정책보다 넓어져도 정책이 다시 걸러
 * 보내지 않으므로, 어긋나는 쪽은 언제나 "덜 보냄"이다.
 *
 * <p><b>대상 좁히기에 쓰는 두 값을 함께 읽는다.</b> 앱 버전은 그 사람이 마지막으로 보낸 앱 이벤트의 버전이다 —
 * 서버가 앱 버전을 따로 적어 두는 곳이 없고(요청 머리에도 없다), 앱 이벤트({@code analytics_events})만 버전을 싣는다.
 * {@code (user_id, received_at)} 색인을 거꾸로 한 줄만 읽는다. 마지막 사용일은 {@code user_daily_activity}의 가장 늦은
 * 날짜이고 기본키 {@code (user_id, day)}로 한 줄만 읽는다. 둘 다 후보 한 사람마다 색인 한 번이라, 후보가 늘어도 이벤트
 * 원장을 훑지 않는다. 조건 판정은 도메인이 한다 — 버전은 숫자로 비교해야 해서 글자 비교인 SQL에 두지 않는다.
 *
 * <p>기기는 APNs만 본다. 발송 어댑터가 APNs 토큰만 읽으므로, 다른 제공자의 토큰만 있는 사람을 세면 받을 수 없는
 * 사람이 받는 사람 수에 들어간다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcMarketingAudienceRepository implements MarketingAudienceRepository {

    private final JdbcTemplate jdbc;

    @Override
    public List<Candidate> candidates(boolean testAccounts) {
        return jdbc.query(
                """
                SELECT u.id, u.timezone, v.app_version, a.last_day
                  FROM users u
                  JOIN notification_settings s ON s.user_id = u.id
                  LEFT JOIN LATERAL (
                       SELECT e.app_version
                         FROM analytics_events e
                        WHERE e.user_id = u.id AND e.app_version IS NOT NULL
                        ORDER BY e.received_at DESC
                        LIMIT 1) v ON TRUE
                  LEFT JOIN LATERAL (
                       SELECT max(d.day) AS last_day
                         FROM user_daily_activity d
                        WHERE d.user_id = u.id) a ON TRUE
                 WHERE u.deleted_at IS NULL
                   AND u.is_test = ?
                   AND s.push_enabled
                   AND s.marketing_agreed_at IS NOT NULL
                   AND s.marketing_push_enabled
                   AND EXISTS (
                       SELECT 1 FROM push_device_tokens t
                        WHERE t.user_id = u.id AND t.provider = 'APNS')
                 ORDER BY u.id
                """,
                (rs, index) -> {
                    Date lastDay = rs.getDate("last_day");
                    return new Candidate(
                            rs.getObject("id", UUID.class),
                            rs.getString("timezone"),
                            rs.getString("app_version"),
                            lastDay == null ? null : lastDay.toLocalDate());
                },
                testAccounts);
    }
}
