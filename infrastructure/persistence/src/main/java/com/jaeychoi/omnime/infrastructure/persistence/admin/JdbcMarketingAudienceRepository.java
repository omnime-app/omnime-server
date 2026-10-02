package com.jaeychoi.omnime.infrastructure.persistence.admin;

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
                SELECT u.id, u.timezone
                  FROM users u
                  JOIN notification_settings s ON s.user_id = u.id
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
                (rs, index) -> new Candidate(rs.getObject("id", UUID.class), rs.getString("timezone")),
                testAccounts);
    }
}
