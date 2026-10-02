package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 함께하는 챌린지 알림 — 누가 했으면 아직 안 한 사람에게, 처음 세 사람까지만. 모두 해내면 모두에게. */
class TogetherChallengePushesTest {

    private static final Instant NOW = Instant.parse("2026-09-28T09:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 9, 28);
    private static final List<UUID> PEOPLE =
            List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

    private final List<String> sent = new ArrayList<>();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(new InMemoryScheduleRepository());
    private final TogetherChallengePushes pushes = new TogetherChallengePushes(sender(), members);
    private final Schedule running = Schedule.create(PEOPLE.getFirst(), running());

    @Test
    void tellsOnlyWhoIsLeftAndOnlyForTheFirstThreeWhoDidIt() {
        members.nicknames.put(PEOPLE.get(1), "민수");

        pushes.checked(running, DAY, PEOPLE.get(1), PEOPLE.subList(0, 2), PEOPLE.subList(2, 5));
        pushes.checked(
                running,
                DAY,
                PEOPLE.get(3),
                List.of(PEOPLE.get(0), PEOPLE.get(1), PEOPLE.get(2), PEOPLE.get(3)),
                List.of(PEOPLE.get(4)));

        assertThat(sent)
                .as("the fourth to check does not trigger another notice")
                .containsExactly(
                        PEOPLE.get(2) + " 러닝 2/5 ‘민수’님이 오늘 했어요. 나도 체크해 볼까요?",
                        PEOPLE.get(3) + " 러닝 2/5 ‘민수’님이 오늘 했어요. 나도 체크해 볼까요?",
                        PEOPLE.get(4) + " 러닝 2/5 ‘민수’님이 오늘 했어요. 나도 체크해 볼까요?");
    }

    @Test
    void tellsEveryoneOnceWhenAllDidIt() {
        pushes.completed(running, DAY, PEOPLE.subList(0, 2));
        pushes.completed(running, DAY, PEOPLE.subList(0, 2));

        assertThat(sent).containsExactly(PEOPLE.get(0) + " 러닝 2/2 오늘 모두 해냈어요.", PEOPLE.get(1) + " 러닝 2/2 오늘 모두 해냈어요.");
    }

    private SendPushNotification sender() {
        InMemoryActiveUsers active = new InMemoryActiveUsers();
        PEOPLE.forEach(active::with);
        return new SendPushNotification(
                active,
                (userId, category) -> true,
                new Ledger(),
                (userId, notification) -> {
                    sent.add(userId + " " + notification.title() + " " + notification.body());
                    return PushDelivery.NONE;
                },
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static NewSchedule running() {
        OffsetDateTime start = DAY.atStartOfDay().atOffset(ZoneOffset.UTC);
        return new NewSchedule("러닝", null, start, start.plusDays(1), true, "UTC", null, null, List.of());
    }

    private static final class Ledger implements PushDeliveryLedger {

        private final Set<String> claimed = new HashSet<>();

        @Override
        public boolean claim(UUID userId, NotificationKey key, Instant now) {
            return claimed.add(userId + "|" + key.value());
        }

        @Override
        public void release(UUID userId, NotificationKey key) {
            claimed.remove(userId + "|" + key.value());
        }

        @Override
        public void forgetSentBefore(Instant threshold) {}
    }
}
