package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.InMemoryPushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.PushRetryPolicy;
import com.jaeychoi.omnime.domain.notification.PushSenderBlocks;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.DroppedShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAsk;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;

/** 근무 연장 알림의 문구(기획 4-1·8-1 그대로)·버튼 묶음·data·갈래·열쇠. 같은 근무는 한 번, 끈 사람에게는 가지 않는다. */
class ShiftOvertimePushesTest {

    private static final UUID SHIFT = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID MINJI = UUID.fromString("00000000-0000-0000-0000-0000000000bb");
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-0000000000cc");

    private final List<PushNotification> sent = new ArrayList<>();
    private final List<String> claimedKeys = new ArrayList<>();
    private final Set<String> claimed = new HashSet<>();
    private final Set<NotificationCategory> turnedOff = new HashSet<>();
    private final List<Runnable> afterCommit = new ArrayList<>();

    private final ShiftOvertimePushes pushes = new ShiftOvertimePushes(
            new SendPushNotification(
                    new InMemoryActiveUsers().with(MINJI),
                    (userId, category) -> !turnedOff.contains(category),
                    new InMemoryPushDeliveryLedger() {
                        @Override
                        public boolean claim(
                                com.jaeychoi.omnime.domain.notification.PendingPush push,
                                Instant now,
                                Instant leaseUntil,
                                Instant expiresAt) {
                            claimedKeys.add(push.key().value());
                            return super.claim(push, now, leaseUntil, expiresAt);
                        }
                    },
                    (userId, notification) -> {
                        sent.add(notification);
                        return new PushDelivery(1, 1);
                    },
                    PushSenderBlocks.NONE,
                    PushRetryPolicy.DEFAULT,
                    afterCommit::add,
                    Clock.fixed(Instant.parse("2026-11-03T06:01:00Z"), ZoneOffset.UTC)),
            TeamDirectory.NONE);

    @Test
    void theAskSaysTheShiftEndedAndOffersTheTwoAnswers() {
        PushNotification notice = ShiftOvertimePushes.askNotice(new ShiftOvertimeAsk(SHIFT, MINJI, "데이", null));

        assertThat(notice.title()).isEqualTo("Omnime");
        assertThat(notice.body()).isEqualTo("오늘 ‘데이’ 근무가 종료됐어요. 연장 근무를 했나요?");
        assertThat(notice.actions()).isEqualTo("SHIFT_OVERTIME_ASK");
        assertThat(notice.data())
                .containsOnlyKeys("type", "scheduleId", "userId")
                .containsEntry("type", "shift_overtime_ask")
                .containsEntry("scheduleId", SHIFT.toString())
                .containsEntry("userId", MINJI.toString());
    }

    @Test
    void withAPlanTheAskConfirmsThePlanAndCarriesItsLength() {
        PushNotification notice = ShiftOvertimePushes.askNotice(
                new ShiftOvertimeAsk(SHIFT, MINJI, "데이", new ShiftOvertime(120, ShiftOvertime.Side.AFTER, "재고 정리")));

        assertThat(notice.body()).isEqualTo("오늘 ‘데이’ 근무가 종료됐어요. 연장 예정 2시간대로 근무했나요?");
        assertThat(notice.actions()).isEqualTo("SHIFT_OVERTIME_PLANNED");
        assertThat(notice.data())
                .containsOnlyKeys("type", "scheduleId", "userId", "plannedMinutes", "plannedSide")
                .containsEntry("plannedMinutes", "120")
                .containsEntry("plannedSide", "AFTER");
        assertThat(ShiftOvertimePushes.askNotice(new ShiftOvertimeAsk(
                                SHIFT, MINJI, "나이트", new ShiftOvertime(100, ShiftOvertime.Side.BEFORE, null)))
                        .body())
                .isEqualTo("오늘 ‘나이트’ 근무가 종료됐어요. 연장 예정 1시간 40분대로 근무했나요?");
    }

    @Test
    void withoutAShiftNameTheAskStillReads() {
        assertThat(ShiftOvertimePushes.askNotice(new ShiftOvertimeAsk(SHIFT, MINJI, " ", null))
                        .body())
                .isEqualTo("오늘 근무가 종료됐어요. 연장 근무를 했나요?");
    }

    @Test
    void lengthsReadAsHoursAndMinutes() {
        assertThat(ShiftOvertimePushes.lengthOf(120)).isEqualTo("2시간");
        assertThat(ShiftOvertimePushes.lengthOf(100)).isEqualTo("1시간 40분");
        assertThat(ShiftOvertimePushes.lengthOf(45)).isEqualTo("45분");
        assertThat(ShiftOvertimePushes.lengthOf(1)).isEqualTo("1분");
        assertThat(ShiftOvertimePushes.lengthOf(720)).isEqualTo("12시간");
    }

    /** 근무마다 한 번 — 같은 근무를 두 번 물어도(겹친 회차) 발송 원장이 두 번째를 막는다. */
    @Test
    void theAskGoesOncePerShiftUnderItsOwnCategory() {
        ShiftOvertimeAsk ask = new ShiftOvertimeAsk(SHIFT, MINJI, "데이", null);

        pushes.asked(ask);
        pushes.asked(ask);
        afterCommit.forEach(Runnable::run);

        assertThat(sent).hasSize(1);
        assertThat(claimedKeys).containsOnly("shift_overtime_ask:" + SHIFT);
    }

    /** "근무 종료 후 연장 여부 묻기"를 끈 사람에게는 가지 않는다. 근무표 알림(모임 갈래)은 그 스위치와 상관없다. */
    @Test
    void theAskRespectsTheSwitch() {
        turnedOff.add(NotificationCategory.SHIFT_OVERTIME_ASK);

        pushes.asked(new ShiftOvertimeAsk(SHIFT, MINJI, "데이", null));
        pushes.dropped(new DroppedShiftOvertime(MINJI, SHIFT, TEAM, LocalDate.of(2026, 11, 3), 120));
        afterCommit.forEach(Runnable::run);

        assertThat(sent).singleElement().satisfies(notice -> assertThat(notice.body())
                .isEqualTo("11월 3일 근무가 바뀌어 남긴 연장 2시간을 삭제했어요."));
    }

    /** 연장 삭제 소식은 커밋된 뒤에만, 근무 × 사람마다 한 번. */
    @Test
    void theDroppedNoticeWaitsForTheCommitAndGoesOnce() {
        DroppedShiftOvertime dropped = new DroppedShiftOvertime(MINJI, SHIFT, TEAM, LocalDate.of(2026, 11, 3), 100);

        pushes.dropped(dropped);
        assertThat(sent).as("커밋 전에는 보내지 않는다").isEmpty();
        pushes.dropped(dropped);
        afterCommit.forEach(Runnable::run);

        assertThat(sent).singleElement().satisfies(notice -> {
            assertThat(notice.title()).isEqualTo("모임");
            assertThat(notice.body()).isEqualTo("11월 3일 근무가 바뀌어 남긴 연장 1시간 40분을 삭제했어요.");
            assertThat(notice.actions()).isNull();
            assertThat(notice.data())
                    .containsEntry("type", "shift_overtime_dropped")
                    .containsEntry("scheduleId", SHIFT.toString())
                    .containsEntry("teamId", TEAM.toString())
                    .containsEntry("date", "2026-11-03")
                    .containsEntry("minutes", "100");
        });
        assertThat(claimedKeys).containsOnly("team:shift-overtime-dropped:" + SHIFT + ":" + MINJI);
        assertThat(ShiftOvertimePushes.droppedNotice(dropped, "카페팀").title()).isEqualTo("카페팀");
    }
}
