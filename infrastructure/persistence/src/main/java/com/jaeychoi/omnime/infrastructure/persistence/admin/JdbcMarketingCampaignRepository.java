package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.admin.directory.MaskedEmail;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingAudienceFilter;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaign;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignRepository;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignStatus;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignSummary;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingDeliveryOutcome;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 광고성 푸시 캠페인과 그 받는 사람. JPA가 아니라 SQL인 이유는 둘이다 — 받는 사람을 <b>한 문장으로 가져가야</b>
 * 하고({@code FOR UPDATE SKIP LOCKED}), 결과를 남길 때 <b>조건부 UPDATE 한 번</b>으로 같은 사람이 두 번 세어지는
 * 것을 막아야 한다. 엔티티로 읽고 고치고 쓰면 두 서버가 같은 사람을 함께 셀 수 있다.
 *
 * <p>APNs 호출은 이 어댑터의 어떤 트랜잭션 안에도 들어오지 않는다. 가져가기는 한 문장이고, 결과는 한 사람마다 짧은
 * 트랜잭션 하나다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcMarketingCampaignRepository implements MarketingCampaignRepository {

    private static final String CURSOR_SEPARATOR = "|";

    private static final String CAMPAIGN_COLUMNS = "c.id, c.title, c.body, c.test, c.requested_by, c.idempotency_key,"
            + " c.status, c.targeted, c.delivered, c.failed, c.skipped, c.opened, c.created_at,"
            + " c.app_version_min, c.app_version_max, c.active_within_days, c.inactive_for_days";

    private static final RowMapper<MarketingCampaign> CAMPAIGN = (rs, index) -> campaign(rs);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public Optional<MarketingCampaign> findByIdempotencyKey(String idempotencyKey) {
        return jdbc
                .query(
                        "SELECT " + CAMPAIGN_COLUMNS + " FROM marketing_push_campaigns c WHERE c.idempotency_key = ?",
                        CAMPAIGN,
                        idempotencyKey)
                .stream()
                .findFirst();
    }

    /**
     * 열쇠가 겹치면 {@code ON CONFLICT DO NOTHING}이 아무것도 쓰지 않는다. 그때는 받는 사람도 쓰지 않고 먼저 들어온
     * 것을 읽어 돌려준다 — 같은 트랜잭션 안이라 먼저 것이 커밋될 때까지 기다린 뒤에 읽힌다.
     */
    @Override
    public MarketingCampaign createIfAbsent(MarketingCampaign campaign, List<UUID> recipients) {
        return transactions.execute(status -> {
            int inserted = jdbc.update(
                    """
                    INSERT INTO marketing_push_campaigns
                        (id, title, body, test, requested_by, idempotency_key, status, targeted, created_at,
                         app_version_min, app_version_max, active_within_days, inactive_for_days)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (idempotency_key) DO NOTHING
                    """,
                    campaign.id(),
                    campaign.title(),
                    campaign.body(),
                    campaign.test(),
                    campaign.requestedBy(),
                    campaign.idempotencyKey(),
                    campaign.status().name(),
                    campaign.targeted(),
                    Timestamp.from(campaign.createdAt()),
                    campaign.filter().appVersionMin(),
                    campaign.filter().appVersionMax(),
                    campaign.filter().activeWithinDays(),
                    campaign.filter().inactiveForDays());
            if (inserted == 0) {
                return findByIdempotencyKey(campaign.idempotencyKey())
                        .orElseThrow(() -> new IllegalStateException("conflicting marketing campaign vanished"));
            }
            jdbc.batchUpdate(
                    "INSERT INTO marketing_push_recipients (campaign_id, user_id) VALUES (?, ?)",
                    recipients,
                    500,
                    (statement, userId) -> {
                        statement.setObject(1, campaign.id());
                        statement.setObject(2, userId);
                    });
            return campaign;
        });
    }

    @Override
    public CursorPage<MarketingCampaignSummary> findPage(String cursor, int limit) {
        List<Object> arguments = new ArrayList<>();
        String where = "";
        Cursor after = Cursor.decode(cursor);
        if (after != null) {
            where = " WHERE (c.created_at, c.id) < (?, ?)";
            arguments.add(Timestamp.from(after.createdAt()));
            arguments.add(after.id());
        }
        arguments.add(limit + 1);
        List<MarketingCampaignSummary> rows = jdbc.query(
                "SELECT " + CAMPAIGN_COLUMNS + ", a.email AS requested_by_email"
                        + " FROM marketing_push_campaigns c JOIN admins a ON a.id = c.requested_by"
                        + where
                        + " ORDER BY c.created_at DESC, c.id DESC LIMIT ?",
                (rs, index) ->
                        new MarketingCampaignSummary(campaign(rs), MaskedEmail.of(rs.getString("requested_by_email"))),
                arguments.toArray());
        Long total = jdbc.queryForObject("SELECT count(*) FROM marketing_push_campaigns", Long.class);

        boolean hasNext = rows.size() > limit;
        List<MarketingCampaignSummary> content = hasNext ? rows.subList(0, limit) : rows;
        String nextCursor = hasNext ? Cursor.encode(content.getLast().campaign()) : null;
        return new CursorPage<>(content, nextCursor, hasNext, Optional.of(total == null ? 0L : total));
    }

    /**
     * 한 문장이다. 고르기와 표시하기가 나뉘면 그 사이에 다른 서버가 같은 사람을 고른다. 잠긴 행은 건너뛰므로 두 서버가
     * 함께 돌면 서로 다른 사람을 가져간다. 오래된 캠페인부터 — id가 UUIDv7이라 생성 순서다.
     */
    @Override
    public List<Claimed> claimPending(int limit, Instant now, Instant staleBefore) {
        return jdbc.query(
                """
                WITH picked AS (
                    SELECT campaign_id, user_id
                      FROM marketing_push_recipients
                     WHERE status = 'PENDING'
                        OR (status = 'CLAIMED' AND claimed_at < ?)
                     ORDER BY campaign_id, user_id
                     LIMIT ?
                       FOR UPDATE SKIP LOCKED
                )
                UPDATE marketing_push_recipients r
                   SET status = 'CLAIMED', claimed_at = ?
                  FROM picked
                  JOIN marketing_push_campaigns c ON c.id = picked.campaign_id
                  JOIN users u ON u.id = picked.user_id
                 WHERE r.campaign_id = picked.campaign_id
                   AND r.user_id = picked.user_id
                RETURNING r.campaign_id, r.user_id, c.title, c.body, u.timezone
                """,
                (rs, index) -> new Claimed(
                        rs.getObject("campaign_id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("title"),
                        rs.getString("body"),
                        rs.getString("timezone")),
                Timestamp.from(staleBefore),
                limit,
                Timestamp.from(now));
    }

    /**
     * 받는 사람 행을 결과로 바꾸는 UPDATE가 열쇠다. 아직 끝나지 않은 행에서만 바뀌므로, 같은 사람의 결과가 두 번 와도
     * 두 번째는 0행이고 수가 늘지 않는다. 그다음 남은 사람이 없으면 캠페인을 끝낸다 — 도착이 하나도 없이 실패만
     * 있으면 FAILED, 그 밖에는 DONE이다.
     */
    @Override
    public void recordOutcome(UUID campaignId, UUID userId, MarketingDeliveryOutcome outcome, Instant now) {
        transactions.executeWithoutResult(status -> {
            int changed = jdbc.update(
                    """
                    UPDATE marketing_push_recipients
                       SET status = ?, finished_at = ?
                     WHERE campaign_id = ? AND user_id = ? AND status IN ('PENDING', 'CLAIMED')
                    """,
                    outcome.name(),
                    Timestamp.from(now),
                    campaignId,
                    userId);
            if (changed == 0) {
                return;
            }
            jdbc.update(
                    "UPDATE marketing_push_campaigns SET " + counterOf(outcome) + " = " + counterOf(outcome)
                            + " + 1 WHERE id = ?",
                    campaignId);
            jdbc.update(
                    """
                    UPDATE marketing_push_campaigns c
                       SET status = CASE WHEN c.delivered = 0 AND c.failed > 0 THEN 'FAILED' ELSE 'DONE' END,
                           finished_at = ?
                     WHERE c.id = ?
                       AND c.status = 'SENDING'
                       AND NOT EXISTS (
                           SELECT 1 FROM marketing_push_recipients r
                            WHERE r.campaign_id = c.id AND r.status IN ('PENDING', 'CLAIMED'))
                    """,
                    Timestamp.from(now),
                    campaignId);
        });
    }

    /**
     * 한 문장이다. 받는 사람 행의 {@code opened_at}이 비어 있고 실제로 닿은(DELIVERED) 행만 바뀌고, 바뀐 행이 있을 때만
     * 캠페인 수가 는다. 같은 사람의 두 번째 요청은 행 잠금을 기다린 뒤 조건을 다시 보고 0행이 된다 — 두 번 세지 않는다.
     */
    @Override
    public boolean recordOpen(UUID campaignId, UUID userId, Instant now) {
        Integer counted = jdbc.queryForObject(
                """
                WITH opened AS (
                    UPDATE marketing_push_recipients
                       SET opened_at = ?
                     WHERE campaign_id = ? AND user_id = ? AND status = 'DELIVERED' AND opened_at IS NULL
                    RETURNING campaign_id
                ), bumped AS (
                    UPDATE marketing_push_campaigns c
                       SET opened = c.opened + 1
                      FROM opened
                     WHERE c.id = opened.campaign_id
                    RETURNING c.id
                )
                SELECT count(*)::int FROM bumped
                """,
                Integer.class,
                Timestamp.from(now),
                campaignId,
                userId);
        return counted != null && counted > 0;
    }

    /** 칸 이름을 열거에서만 고른다. 바깥 값이 SQL에 들어가지 않는다. */
    private static String counterOf(MarketingDeliveryOutcome outcome) {
        return switch (outcome) {
            case DELIVERED -> "delivered";
            case FAILED -> "failed";
            case SKIPPED -> "skipped";
        };
    }

    private static MarketingCampaign campaign(ResultSet rs) throws SQLException {
        return new MarketingCampaign(
                rs.getObject("id", UUID.class),
                rs.getString("title"),
                rs.getString("body"),
                rs.getBoolean("test"),
                new MarketingAudienceFilter(
                        rs.getString("app_version_min"),
                        rs.getString("app_version_max"),
                        rs.getObject("active_within_days", Integer.class),
                        rs.getObject("inactive_for_days", Integer.class)),
                rs.getObject("requested_by", UUID.class),
                rs.getString("idempotency_key"),
                MarketingCampaignStatus.valueOf(rs.getString("status")),
                rs.getLong("targeted"),
                rs.getLong("delivered"),
                rs.getLong("failed"),
                rs.getLong("skipped"),
                rs.getLong("opened"),
                rs.getTimestamp("created_at").toInstant());
    }

    /** 만든 시각과 id. 읽을 수 없는 커서는 없는 것으로 본다 — 첫 페이지가 나갈 뿐이다(회원 목록과 같다). */
    private record Cursor(Instant createdAt, UUID id) {

        static String encode(MarketingCampaign last) {
            String raw = last.createdAt().toString() + CURSOR_SEPARATOR + last.id();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        static Cursor decode(String cursor) {
            if (cursor == null || cursor.isBlank()) {
                return null;
            }
            try {
                String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
                int separator = raw.lastIndexOf(CURSOR_SEPARATOR);
                if (separator <= 0) {
                    return null;
                }
                return new Cursor(
                        Instant.parse(raw.substring(0, separator)), UUID.fromString(raw.substring(separator + 1)));
            } catch (RuntimeException unreadable) {
                return null;
            }
        }
    }
}
