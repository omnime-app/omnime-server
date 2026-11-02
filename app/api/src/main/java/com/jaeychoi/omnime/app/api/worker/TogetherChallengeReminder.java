package com.jaeychoi.omnime.app.api.worker;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherChallenges;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherLedger;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 함께하는 챌린지의 저녁 알림 — "오늘 2명 남았어요". 누구 한 명은 했고 아직 모두는 아닐 때, 안 한 사람에게만 하루 한 번.
 * 종일 회차는 받는 사람 시간대의 오후 9시, 시각이 있는 회차는 끝나기 1시간 전부터 보낸다(2026-09-26 결정).
 *
 * <p>몇 분마다 훑고, 같은 알림은 발송 원장이 막는다 — 보낼 때가 지났는지만 보면 된다. 훑는 대상은 지금 체크할 수 있는 사람이
 * 함께하는 일정뿐이라 적다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TogetherChallengeReminder {

    static final LocalTime ALL_DAY_REMINDER = LocalTime.of(21, 0);
    static final Duration BEFORE_END = Duration.ofHours(1);

    private final TogetherLedger ledger;
    private final TogetherChallenges together;
    private final GetUserProfile profiles;
    private final SendPushNotification push;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${schedule.sharing.together-remind-interval}")
    void remindWhoIsLeft() {
        try {
            ledger.ownersOfSchedulesWithOpenPeriods().forEach(this::remindOne);
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("together challenge reminder failed: {}", failure.toString(), failure);
        }
    }

    private void remindOne(UUID scheduleId, UUID ownerId) {
        together.waitingToday(ownerId, scheduleId).ifPresent(waiting -> {
            Instant now = clock.instant();
            PushNotification notice = new PushNotification(
                    waiting.schedule().title() + " " + waiting.checked() + "/" + waiting.of(),
                    "오늘 " + (waiting.of() - waiting.checked()) + "명 남았어요. 나도 체크해 주세요.",
                    Map.of(
                            "type", "shared_challenge",
                            "scheduleId", scheduleId.toString(),
                            "occurrenceDate", waiting.date().toString()));
            for (UUID user : waiting.waiting()) {
                Instant due = waiting.allDay()
                        ? waiting.date()
                                .atTime(ALL_DAY_REMINDER)
                                .atZone(zoneOf(user))
                                .toInstant()
                        : waiting.endsAt().minus(BEFORE_END);
                if (now.isBefore(due)) {
                    continue;
                }
                try {
                    push.send(
                            user,
                            NotificationCategory.SHARED_CHALLENGE,
                            NotificationKey.sharedChallenge(scheduleId, waiting.date(), "waiting"),
                            notice);
                } catch (RuntimeException failed) {
                    log.warn(
                            "together reminder push failed: user={} schedule={}: {}",
                            user,
                            scheduleId,
                            failed.toString());
                }
            }
        });
    }

    private ZoneId zoneOf(UUID user) {
        return profiles.byId(user).user().timezone();
    }
}
