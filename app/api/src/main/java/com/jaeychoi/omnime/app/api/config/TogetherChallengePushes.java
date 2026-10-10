package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherEvents;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 함께하는 챌린지의 알림 — 누가 했을 때(아직 안 한 사람에게), 모두 해냈을 때(모두에게). 저녁 알림은
 * {@code TogetherChallengeReminder}가 보낸다. 누르면 그 챌린지의 그 회차가 열린다 — 앱의 일정 알림과 같은 칸이다.
 *
 * <p>보내다 실패해도 체크는 그대로다. 받는 사람 하나의 실패가 다른 사람의 알림이나 체크 응답을 막지 않게 여기서 삼키고 남긴다.
 */
@Slf4j
@RequiredArgsConstructor
final class TogetherChallengePushes implements TogetherEvents {

    /**
     * 한 회차에 "누가 했어요"를 보내는 사람 수. 처음 세 사람까지만 알린다 — 30명 챌린지면 안 한 사람이 스물아홉 통을 받게
     * 된다(2026-09-26 결정). 그 뒤로는 "모두 해냈어요"와 저녁 알림만 간다.
     */
    static final int CHECKED_NOTICES = 3;

    private final SendPushNotification push;
    private final ScheduleMembers members;

    @Override
    public void checked(Schedule schedule, LocalDate date, UUID actor, List<UUID> checkedInOrder, List<UUID> waiting) {
        if (checkedInOrder.indexOf(actor) >= CHECKED_NOTICES) {
            return;
        }
        String name = members.nicknamesOf(List.of(actor)).getOrDefault(actor, "함께하는 사람");
        int of = checkedInOrder.size() + waiting.size();
        PushNotification notice = new PushNotification(
                title(schedule, checkedInOrder.size(), of), name + " 님이 오늘 해냈어요. 나도 도전해 볼까요?", data(schedule, date));
        waiting.forEach(user ->
                send(actor, user, NotificationKey.sharedChallenge(schedule.id(), date, "checked:" + actor), notice));
    }

    @Override
    public void completed(Schedule schedule, LocalDate date, List<UUID> participants) {
        PushNotification notice = new PushNotification(
                title(schedule, participants.size(), participants.size()), "오늘 모두 해냈어요.", data(schedule, date));
        participants.forEach(
                user -> send(null, user, NotificationKey.sharedChallenge(schedule.id(), date, "completed"), notice));
    }

    static String title(Schedule schedule, int checked, int of) {
        return schedule.title() + " " + checked + "/" + of;
    }

    static Map<String, String> data(Schedule schedule, LocalDate date) {
        return Map.of(
                "type", "shared_challenge",
                "scheduleId", schedule.id().toString(),
                "occurrenceDate", date.toString());
    }

    /**
     * @param actor 이 알림을 일으킨 사람. 받는 사람과 차단 관계면 보내지 않는다(N1). 모임 전체·정기 작업의 알림은 비운다(N2)
     */
    private void send(UUID actor, UUID user, NotificationKey key, PushNotification notice) {
        try {
            push.sendFrom(actor, user, NotificationCategory.SHARED_CHALLENGE, key, notice);
        } catch (RuntimeException failed) {
            log.warn("together challenge push failed: user={} key={}: {}", user, key.value(), failed.toString());
        }
    }
}
