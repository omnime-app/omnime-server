package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.support.common.AfterCommit;

/**
 * 문의 답변 알림 — 문구와 탭 정보, 커밋 뒤에만, 문의 하나에 한 번, 마스터 스위치를 끈 사람에게는 보내지 않는다. 정지된 사람에게는 가고 탈퇴한
 * 사람에게는 가지 않는다.
 */
class InquiryAnsweredPushesTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final UUID asker = UUID.randomUUID();
    private final UUID inquiryId = UUID.randomUUID();
    private final List<Sent> sent = new ArrayList<>();
    private final List<NotificationCategory> askedCategories = new ArrayList<>();
    private final Set<UUID> pushOff = new HashSet<>();
    private final InMemoryActiveUsers active = new InMemoryActiveUsers().with(asker);
    private final Commit commit = new Commit();
    private final InquiryAnsweredPushes pushes = new InquiryAnsweredPushes(sender(), commit);

    @Test
    void tellsTheAskerWithTheQuotedTitleAndWhereToGo() {
        pushes.answered(asker, inquiryId, "동기화가 멈춰요");
        commit.commit();

        assertThat(sent)
                .containsExactly(new Sent(
                        asker,
                        "문의에 답변이 왔어요",
                        "‘동기화가 멈춰요’",
                        Map.of("type", "inquiry_answered", "inquiryId", inquiryId.toString())));
        assertThat(askedCategories).containsExactly(NotificationCategory.MODERATION);
    }

    @Test
    void sendsNothingUntilTheAnswerIsCommitted() {
        pushes.answered(asker, inquiryId, "동기화가 멈춰요");

        assertThat(sent).isEmpty();
        commit.rollback();
        assertThat(sent).isEmpty();
    }

    /** 같은 답의 알림은 두 번 가지 않는다 — 커밋 뒤 일이 두 번 돌아도 장부 키(문의 하나)가 막는다. */
    @Test
    void neverSendsTheSameAnswerTwice() {
        pushes.answered(asker, inquiryId, "동기화가 멈춰요");
        pushes.answered(asker, inquiryId, "동기화가 멈춰요");
        commit.commit();
        pushes.answered(asker, inquiryId, "동기화가 멈춰요");
        commit.commit();

        assertThat(sent).hasSize(1);
    }

    @Test
    void anotherInquirysAnswerIsItsOwnNotice() {
        pushes.answered(asker, inquiryId, "동기화가 멈춰요");
        pushes.answered(asker, UUID.randomUUID(), "Plus 결제 문의");
        commit.commit();

        assertThat(sent).extracting(Sent::body).containsExactly("‘동기화가 멈춰요’", "‘Plus 결제 문의’");
    }

    @Test
    void respectsTheMasterSwitchAndSkipsAnInactiveAccount() {
        UUID gone = UUID.randomUUID();
        pushOff.add(asker);

        pushes.answered(asker, inquiryId, "동기화가 멈춰요");
        pushes.answered(gone, UUID.randomUUID(), "탈퇴 전 문의");
        commit.commit();

        assertThat(sent).isEmpty();
    }

    /** 정지 사유를 물은 사람이 답이 온 것을 알 길이 이 알림뿐이라 정지된 계정에도 간다(기획 2026-10-28). */
    @Test
    void reachesASuspendedAsker() {
        active.suspend(asker);

        pushes.answered(asker, inquiryId, "정지 사유가 궁금해요");
        commit.commit();

        assertThat(sent).extracting(Sent::user).containsExactly(asker);
    }

    @Test
    void skipsAWithdrawnAsker() {
        active.withdraw(asker);

        pushes.answered(asker, inquiryId, "탈퇴 전 문의");
        commit.commit();

        assertThat(sent).isEmpty();
    }

    @Test
    void theDeliveryKeyIsTheInquiry() {
        assertThat(NotificationKey.inquiryAnswered(inquiryId).value())
                .isEqualTo("moderation:inquiry:" + inquiryId + ":answered");
    }

    private SendPushNotification sender() {
        return new SendPushNotification(
                active,
                (userId, category) -> {
                    askedCategories.add(category);
                    return !pushOff.contains(userId);
                },
                new Ledger(),
                (userId, notification) -> {
                    sent.add(Sent.of(userId, notification));
                    return new PushDelivery(1, 1);
                },
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private record Sent(UUID user, String title, String body, Map<String, String> data) {

        static Sent of(UUID user, PushNotification notification) {
            return new Sent(user, notification.title(), notification.body(), notification.data());
        }
    }

    /** 커밋 뒤로 미룬 일을 들고 있다가 시험이 커밋하면 돌린다. */
    private static final class Commit implements AfterCommit {

        private final List<Runnable> pending = new ArrayList<>();

        @Override
        public void run(Runnable action) {
            pending.add(action);
        }

        void commit() {
            pending.forEach(Runnable::run);
            pending.clear();
        }

        void rollback() {
            pending.clear();
        }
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
