package com.jaeychoi.omnime.app.api.config;

import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.overtime.DroppedShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAsk;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 근무 연장 알림 둘(연장 기획 4-1·8-1 문구 그대로, #533 설계 메모 1).
 *
 * <ul>
 *   <li>근무 종료 알림 — 제목 "Omnime", 본문 "오늘 ‘데이’ 근무가 종료됐어요. 연장 근무를 했나요?", 버튼 [안 했어요] [했어요](묶음
 *       {@value #ASK_ACTIONS}). 연장 예정이 있으면 "오늘 ‘데이’ 근무가 종료됐어요. 연장 예정 2시간대로 근무했나요?", 버튼 [예정대로 기록]
 *       [시간 변경](묶음 {@value #PLANNED_ACTIONS}). 갈래는 {@link NotificationCategory#SHIFT_OVERTIME_ASK}("근무 종료 후 연장 여부 묻기"),
 *       열쇠 {@link NotificationKey#shiftOvertimeAsk}(근무마다 한 번).
 *   <li>연장 삭제 — "11월 3일 근무가 바뀌어 남긴 연장 2시간을 삭제했어요." 제목은 모임 이름(근무표 알림과 같다). 근무표 일이라 갈래는
 *       {@link NotificationCategory#TEAM}, 열쇠 {@link NotificationKey#shiftOvertimeDropped}(근무 × 사람). 커밋된 뒤에만 보낸다.
 * </ul>
 *
 * <p>둘 다 시스템 알림이라 차단을 보지 않는다(받는 사람 자신의 근무만 말한다). 근무 이름·모임 이름은 사용자가 쓴 글이라 로그에 남기지 않는다.
 * 보내다 실패해도 다시 보내지 않는다 — 재시도 큐는 없다.
 */
@Slf4j
@RequiredArgsConstructor
final class ShiftOvertimePushes implements ShiftOvertimeEvents {

    static final String ASK_TITLE = "Omnime";

    /** [안 했어요] [했어요] — 앱이 이 이름으로 iOS 알림 카테고리를 등록한다. */
    static final String ASK_ACTIONS = "SHIFT_OVERTIME_ASK";

    /** [예정대로 기록] [시간 변경]. */
    static final String PLANNED_ACTIONS = "SHIFT_OVERTIME_PLANNED";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN);

    private final SendPushNotification push;
    private final TeamDirectory teams;
    private final AfterCommit afterCommit;

    @Override
    public void asked(ShiftOvertimeAsk ask) {
        try {
            push.send(
                    ask.userId(),
                    NotificationCategory.SHIFT_OVERTIME_ASK,
                    NotificationKey.shiftOvertimeAsk(ask.scheduleId()),
                    askNotice(ask));
        } catch (RuntimeException failed) {
            log.warn("shift overtime ask push failed: schedule={}: {}", ask.scheduleId(), failed.toString());
        }
    }

    static PushNotification askNotice(ShiftOvertimeAsk ask) {
        QuotedTitle name = new QuotedTitle(ask.shiftName());
        String ended = name.isBlank() ? "오늘 근무가 종료됐어요." : "오늘 " + name.quoted() + " 근무가 종료됐어요.";
        Map<String, String> data = new HashMap<>();
        data.put("type", "shift_overtime_ask");
        data.put("scheduleId", ask.scheduleId().toString());
        data.put("userId", ask.userId().toString());
        if (!ask.hasPlan()) {
            return new PushNotification(ASK_TITLE, ended + " 연장 근무를 했나요?", data, ASK_ACTIONS);
        }
        data.put("plannedMinutes", Integer.toString(ask.planned().minutes()));
        data.put("plannedSide", ask.planned().side().name());
        return new PushNotification(
                ASK_TITLE, ended + " 연장 예정 " + lengthOf(ask.planned().minutes()) + "대로 근무했나요?", data, PLANNED_ACTIONS);
    }

    /** 모임 이름은 지금(트랜잭션 안에서) 읽는다. 보내기는 커밋된 뒤다. */
    @Override
    public void dropped(DroppedShiftOvertime dropped) {
        PushNotification notice = droppedNotice(dropped, teamNameOf(dropped.teamId()));
        NotificationKey key = NotificationKey.shiftOvertimeDropped(dropped.scheduleId(), dropped.userId());
        afterCommit.run(() -> {
            try {
                push.send(dropped.userId(), NotificationCategory.TEAM, key, notice);
            } catch (RuntimeException failed) {
                log.warn(
                        "shift overtime dropped push failed: user={} schedule={}: {}",
                        dropped.userId(),
                        dropped.scheduleId(),
                        failed.toString());
            }
        });
    }

    static PushNotification droppedNotice(DroppedShiftOvertime dropped, String teamName) {
        QuotedTitle team = new QuotedTitle(teamName);
        return new PushNotification(
                team.isBlank() ? TeamPushes.FALLBACK_TITLE : team.title(),
                dropped.day().format(DAY) + " 근무가 바뀌어 남긴 연장 " + lengthOf(dropped.minutes()) + "을 삭제했어요.",
                Map.of(
                        "type", "shift_overtime_dropped",
                        "scheduleId", dropped.scheduleId().toString(),
                        "teamId", dropped.teamId().toString(),
                        "date", dropped.day().toString(),
                        "minutes", Integer.toString(dropped.minutes())));
    }

    /**
     * 연장 길이 — "2시간", "1시간 40분", "45분"(연장 기획 4절). 끝 글자가 늘 받침이 있는 "간"·"분"이라 뒤의 조사는 "을"로 굳는다.
     *
     * @param minutes 1~720
     */
    static String lengthOf(int minutes) {
        int hours = minutes / 60;
        int rest = minutes % 60;
        if (hours == 0) {
            return rest + "분";
        }
        return rest == 0 ? hours + "시간" : hours + "시간 " + rest + "분";
    }

    private String teamNameOf(UUID teamId) {
        return Optional.ofNullable(teams.cardsOf(List.of(teamId)).get(teamId))
                .map(TeamCard::name)
                .orElse("");
    }
}
