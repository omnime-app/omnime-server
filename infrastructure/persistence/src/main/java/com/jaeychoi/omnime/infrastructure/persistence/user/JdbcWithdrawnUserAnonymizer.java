package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.user.account.WithdrawnUserAnonymizer;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 탈퇴 유예가 끝난 계정의 계정 정보를 한 트랜잭션에서 지운다. 무엇을 남기는지는
 * {@link WithdrawnUserAnonymizer}에 있다.
 *
 * <p><b>첫 문장이 조건부 UPDATE다.</b> 이미 지웠거나 그사이 복구된 계정은 여기서 0행이 되고 나머지를
 * 건드리지 않는다. 여러 인스턴스가 같은 계정을 동시에 집어도 행 잠금이 한쪽만 통과시킨다.
 *
 * <p><b>연동 행은 지우지 않고 비운다.</b> 받은 메시지와 그 메시지로 만든 해석 잡이 연동 행에
 * {@code ON DELETE CASCADE}로 걸려 있어, 행을 지우면 남기기로 한 메시지까지 사라진다. 대신 자격증명과
 * 계정 정보를 비우고 외부 계정 id를 바꿔 어떤 제공자 이벤트와도 다시 맞지 않게 한다.
 *
 * <p>프로필 사진은 가리키는 칸만 비운다. 파일과 자산 행은 이 트랜잭션이 커밋된 뒤
 * {@code AnonymizeWithdrawnUsers}가 지운다 — 저장소 호출을 DB 트랜잭션 안에 두지 않는다.
 *
 * <p>닉네임은 비울 수 없는 칸이라 사람을 알아볼 수 없는 값으로 바꾼다. 사용자 id에서 만들어 유니크
 * 인덱스와 부딪히지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcWithdrawnUserAnonymizer implements WithdrawnUserAnonymizer {

    private static final String CONNECTIONS_OF_USER = "SELECT id FROM integration_connections WHERE user_id = ?";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public boolean anonymize(UUID userId, Instant anonymizedAt) {
        return Boolean.TRUE.equals(transactions.execute(status -> {
            int marked = jdbc.update(
                    """
                    UPDATE users
                    SET nickname = 'withdrawn-' || replace(id::text, '-', ''),
                        profile_photo_asset_id = NULL,
                        anonymized_at = ?,
                        updated_at = NOW()
                    WHERE id = ? AND deleted_at IS NOT NULL AND anonymized_at IS NULL
                    """,
                    anonymizedAt.atOffset(ZoneOffset.UTC),
                    userId);
            if (marked == 0) {
                return false;
            }

            jdbc.update("DELETE FROM social_identities WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM notification_settings WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM automation_settings WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM push_device_tokens WHERE user_id = ?", userId);
            // 서버가 읽는 캘린더의 이음과 서명 비밀값. 기기 짝은 일정과 함께 남는다(지금까지와 같음).
            jdbc.update(
                    """
                    DELETE FROM calendar_event_links l USING calendar_connections c
                     WHERE l.connection_id = c.id AND c.user_id = ? AND c.reader = 'SERVER' AND l.state = 'LINKED'
                    """,
                    userId);
            jdbc.update("UPDATE calendar_connections SET mark_secret = NULL WHERE user_id = ?", userId);
            // CALENDAR-TABLES-LEGACY: 옛 표에 새 표와 짝 없이 남은 행도 비운다 — B에서 옛 표와 함께 지운다.
            jdbc.update("DELETE FROM calendar_sync_links WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM calendar_sync_identities WHERE user_id = ?", userId);
            jdbc.update(
                    "DELETE FROM integration_message_subscriptions WHERE connection_id IN (" + CONNECTIONS_OF_USER
                            + ")",
                    userId);
            jdbc.update("DELETE FROM integration_rooms WHERE connection_id IN (" + CONNECTIONS_OF_USER + ")", userId);
            // 주기적으로 읽던 방의 차례·지문·보내지 않은 글. 지문과 상자는 외래 키가 함께 지운다.
            jdbc.update(
                    "DELETE FROM integration_poll_rooms WHERE connection_id IN (" + CONNECTIONS_OF_USER + ")", userId);
            jdbc.update(
                    """
                    UPDATE integration_connections
                    SET external_account_id = 'withdrawn-' || id::text,
                        email = NULL,
                        account_label = NULL,
                        access_token_enc = NULL,
                        refresh_token_enc = NULL,
                        access_token_expires_at = NULL,
                        refresh_token_expires_at = NULL,
                        status = 'NEEDS_RECONSENT',
                        updated_at = NOW()
                    WHERE user_id = ?
                    """,
                    userId);
            jdbc.update("UPDATE inquiries SET contact_email = NULL WHERE user_id = ?", userId);
            // 탈퇴 사유는 사람과 끊고 남긴다 — 사유·글·가입 후 일수·탈퇴 시각은 추이로 읽는다.
            jdbc.update("UPDATE withdrawal_feedback SET user_id = NULL WHERE user_id = ?", userId);
            return true;
        }));
    }
}
