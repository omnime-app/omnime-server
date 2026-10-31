package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface NotificationSettingsJpaRepository extends JpaRepository<NotificationSettingsEntity, UUID> {

    /**
     * 설정 한 벌 쓰기. <b>읽고-고쳐-쓰지 않고 한 문장으로 끝낸다.</b>
     *
     * <p>{@code ON CONFLICT}가 필요한 이유는 최초 생성이 겹치기 때문이다. 온보딩 직후 앱이 설정을 두
     * 번 보내면 둘 다 "행이 없다"를 읽고 둘 다 INSERT를 시도해, 한쪽이 기본키 충돌로 죽는다.
     * JPA {@code save}는 id가 이미 정해져 있고 {@code @Version}이 없어 SELECT 후 INSERT(merge)로
     * 풀리므로 이 창을 그대로 갖는다.
     *
     * <p><b>{@code :write*}가 참인 칸만 덮어쓴다.</b> 행이 이미 있을 때 나머지 칸을 함께 쓰면, 서로
     * 다른 스위치를 동시에 끈 두 요청 중 하나가 상대의 변경을 자기가 읽어 둔 옛 값으로 되돌린다 —
     * 둘 다 200을 받고도 스위치 하나는 켜진 채로 남는다. 판정은 애플리케이션이 아니라 DB가 한다:
     * 갱신 대상 행을 잠근 뒤에 {@code notification_settings.<컬럼>}을 읽으므로, 그 값은 언제나 앞선
     * 요청이 커밋한 최신 값이다.
     *
     * <p>{@code EXCLUDED}는 INSERT가 시도했던 값이다. 같은 파라미터를 두 번 적지 않으려고 쓴다.
     *
     * <p>{@code marketing_agreed_at}만 {@code :write} 깃발이 따로 있다. 비어 있음이 "미동의"라는 값이라
     * {@code null}로 "안 바꿈"을 나타낼 수 없다.
     *
     * <p>{@code updated_at}도 쓰는 칸이 하나라도 있을 때만 옮긴다. 아무 칸도 안 쓰는 패치("없으면
     * 만들어라")까지 시각을 밀면 <b>설정을 열어 보기만 해도 마지막으로 바뀐 시각이 오늘이 된다</b> —
     * V19가 마케팅 동의 시각을 복구할 때 근사치로 쓴 값이라 그 뜻이 흐려지면 안 된다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    INSERT INTO notification_settings (
                        user_id, push_enabled, requested_analysis_enabled,
                        event_reminder_enabled, held_request_enabled, marketing_push_enabled,
                        marketing_agreed_at, shared_challenge_enabled, team_enabled, shift_overtime_ask_enabled, updated_at)
                    VALUES (
                        :userId, :pushEnabled, :requestedAnalysisEnabled,
                        :eventReminderEnabled, :heldRequestEnabled, :marketingPushEnabled,
                        CAST(:marketingAgreedAt AS TIMESTAMPTZ), :sharedChallengeEnabled, :teamEnabled,
                        :shiftOvertimeAskEnabled, NOW())
                    ON CONFLICT (user_id) DO UPDATE SET
                        push_enabled = CASE WHEN :writePushEnabled
                            THEN EXCLUDED.push_enabled ELSE notification_settings.push_enabled END,
                        requested_analysis_enabled = CASE WHEN :writeRequestedAnalysisEnabled
                            THEN EXCLUDED.requested_analysis_enabled
                            ELSE notification_settings.requested_analysis_enabled END,
                        event_reminder_enabled = CASE WHEN :writeEventReminderEnabled
                            THEN EXCLUDED.event_reminder_enabled
                            ELSE notification_settings.event_reminder_enabled END,
                        held_request_enabled = CASE WHEN :writeHeldRequestEnabled
                            THEN EXCLUDED.held_request_enabled
                            ELSE notification_settings.held_request_enabled END,
                        marketing_push_enabled = CASE WHEN :writeMarketingPushEnabled
                            THEN EXCLUDED.marketing_push_enabled
                            ELSE notification_settings.marketing_push_enabled END,
                        marketing_agreed_at = CASE WHEN :writeMarketingAgreedAt
                            THEN EXCLUDED.marketing_agreed_at
                            ELSE notification_settings.marketing_agreed_at END,
                        shared_challenge_enabled = CASE WHEN :writeSharedChallengeEnabled
                            THEN EXCLUDED.shared_challenge_enabled
                            ELSE notification_settings.shared_challenge_enabled END,
                        team_enabled = CASE WHEN :writeTeamEnabled
                            THEN EXCLUDED.team_enabled
                            ELSE notification_settings.team_enabled END,
                        shift_overtime_ask_enabled = CASE WHEN :writeShiftOvertimeAskEnabled
                            THEN EXCLUDED.shift_overtime_ask_enabled
                            ELSE notification_settings.shift_overtime_ask_enabled END,
                        updated_at = CASE WHEN :writePushEnabled
                                OR :writeRequestedAnalysisEnabled OR :writeEventReminderEnabled
                                OR :writeHeldRequestEnabled OR :writeMarketingPushEnabled
                                OR :writeMarketingAgreedAt OR :writeSharedChallengeEnabled OR :writeTeamEnabled
                                OR :writeShiftOvertimeAskEnabled
                            THEN CLOCK_TIMESTAMP() ELSE notification_settings.updated_at END
                    """,
            nativeQuery = true)
    void upsert(
            @Param("userId") UUID userId,
            @Param("pushEnabled") boolean pushEnabled,
            @Param("requestedAnalysisEnabled") boolean requestedAnalysisEnabled,
            @Param("eventReminderEnabled") boolean eventReminderEnabled,
            @Param("heldRequestEnabled") boolean heldRequestEnabled,
            @Param("marketingPushEnabled") boolean marketingPushEnabled,
            @Param("marketingAgreedAt") Instant marketingAgreedAt,
            @Param("sharedChallengeEnabled") boolean sharedChallengeEnabled,
            @Param("teamEnabled") boolean teamEnabled,
            @Param("shiftOvertimeAskEnabled") boolean shiftOvertimeAskEnabled,
            @Param("writePushEnabled") boolean writePushEnabled,
            @Param("writeRequestedAnalysisEnabled") boolean writeRequestedAnalysisEnabled,
            @Param("writeEventReminderEnabled") boolean writeEventReminderEnabled,
            @Param("writeHeldRequestEnabled") boolean writeHeldRequestEnabled,
            @Param("writeMarketingPushEnabled") boolean writeMarketingPushEnabled,
            @Param("writeMarketingAgreedAt") boolean writeMarketingAgreedAt,
            @Param("writeSharedChallengeEnabled") boolean writeSharedChallengeEnabled,
            @Param("writeTeamEnabled") boolean writeTeamEnabled,
            @Param("writeShiftOvertimeAskEnabled") boolean writeShiftOvertimeAskEnabled);
}
