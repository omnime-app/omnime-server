package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.ask.AskStatus;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 신청 받기 알림 문구(계약 그대로)와 중복 막기 열쇠. 멤버에게 가는 문구는 남을 싣지 않는다. */
class RosterRequestPushesTest {

    private static final UUID ROSTER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-0000000000dd");
    private static final UUID MINJI = UUID.fromString("00000000-0000-0000-0000-0000000000bb");
    private static final UUID ASK = UUID.fromString("00000000-0000-0000-0000-0000000000ee");
    private static final Roster ROSTER_ROW = new Roster(
            ROSTER,
            TEAM,
            "12월 근무표",
            LocalDate.of(2026, 12, 1),
            LocalDate.of(2026, 12, 31),
            RosterMode.REQUESTS,
            RosterStatus.REQUESTING,
            Instant.parse("2026-11-25T09:00:00Z"),
            RosterFixtures.cafe(),
            null,
            0,
            UUID.randomUUID(),
            Instant.EPOCH,
            Instant.EPOCH,
            ZoneId.of("Asia/Seoul"),
            RosterDetails.none(),
            null,
            0);

    @Test
    void requestNoticesUseTheDeadlineInTheRosterTimezone() {
        assertThat(RosterRequestPushes.openedNotice(ROSTER_ROW, "카페팀").body())
                .isEqualTo("카페팀 12월 근무표 신청을 받고 있어요. 11월 25일(수) 18:00까지 신청해 주세요.");
        assertThat(RosterRequestPushes.dueNotice(ROSTER_ROW, "카페팀").body()).isEqualTo("카페팀 12월 근무표 신청이 내일 마감돼요.");
        assertThat(RosterRequestPushes.remindedNotice(ROSTER_ROW, "카페팀").body())
                .isEqualTo("카페팀 12월 근무표 신청을 기다리고 있어요. 11월 25일(수) 18:00까지 신청해 주세요.");

        PushNotification opened = RosterRequestPushes.openedNotice(ROSTER_ROW, "카페팀");
        assertThat(opened.title()).isEqualTo("카페팀");
        assertThat(opened.data())
                .containsOnlyKeys("type", "rosterId", "teamId")
                .containsEntry("type", "roster_requests")
                .containsEntry("rosterId", ROSTER.toString())
                .containsEntry("teamId", TEAM.toString());
    }

    /** 마감 바뀜 — 새 마감을 근무표 시간대로 말하고, 누르면 "내 신청"을 여는 신청 알림 갈래다. 로/으로는 읽는 소리를 따른다. */
    @Test
    void aMovedDeadlineNoticeSaysTheNewDeadlineAndOpensMyRequest() {
        Roster moved = ROSTER_ROW.withRequestDeadline(Instant.parse("2026-11-27T09:00:00Z"), Instant.EPOCH);

        PushNotification notice = RosterRequestPushes.deadlineChangedNotice(moved, "카페팀");

        assertThat(notice.title()).isEqualTo("카페팀");
        assertThat(notice.body()).isEqualTo("카페팀 12월 근무표 신청 마감이 11월 27일(금) 18:00로 바뀌었어요.");
        assertThat(notice.data())
                .containsOnlyKeys("type", "rosterId", "teamId")
                .containsEntry("type", "roster_requests")
                .containsEntry("rosterId", ROSTER.toString())
                .containsEntry("teamId", TEAM.toString());
        assertThat(RosterRequestPushes.deadlineChangedNotice(
                                ROSTER_ROW.withRequestDeadline(Instant.parse("2026-11-27T09:30:00Z"), Instant.EPOCH),
                                "카페팀")
                        .body())
                .isEqualTo("카페팀 12월 근무표 신청 마감이 11월 27일(금) 18:30으로 바뀌었어요.");
        assertThat(RosterRequestPushes.deadlineChangedNotice(moved, "").body())
                .as("모임 이름이 없으면 근무표 이름만")
                .isEqualTo("12월 근무표 신청 마감이 11월 27일(금) 18:00로 바뀌었어요.");
    }

    /**
     * 열쇠는 바꾸기 하나를 가리킨다 — A→B→C→B는 세 통이고 마지막이 B를 말한다. 같은 바꾸기를 두 번 배달하면(다시 시도·두 번 커밋) 한 통이다.
     */
    @Test
    void eachDeadlineChangeIsDeliveredOnceEvenWhenItReturnsToAnEarlierValue() {
        List<String> sent = new ArrayList<>();
        Set<String> claimed = new HashSet<>();
        PushDeliveryLedger ledger = new PushDeliveryLedger() {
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
        };
        SendPushNotification push = new SendPushNotification(
                new InMemoryActiveUsers().with(MINJI),
                (userId, category) -> true,
                ledger,
                (userId, notification) -> {
                    sent.add(notification.body());
                    return new PushDelivery(1, 1);
                },
                Clock.fixed(Instant.parse("2026-11-21T00:00:00Z"), ZoneOffset.UTC));
        RosterRequestPushes pushes = new RosterRequestPushes(
                push, TeamDirectory.NONE, new InMemoryScheduleMembers(new InMemoryScheduleRepository()), Runnable::run);
        Instant b = Instant.parse("2026-11-26T09:00:00Z");
        Instant c = Instant.parse("2026-11-27T09:00:00Z");
        Roster toB = moved(b, "2026-11-21T01:00:00.000001Z");
        Roster toC = moved(c, "2026-11-21T02:00:00Z");
        Roster backToB = moved(b, "2026-11-21T03:00:00Z");

        pushes.deadlineChanged(toB, List.of(MINJI));
        pushes.deadlineChanged(toC, List.of(MINJI));
        pushes.deadlineChanged(backToB, List.of(MINJI));
        pushes.deadlineChanged(backToB, List.of(MINJI));

        assertThat(sent)
                .containsExactly(
                        "12월 근무표 신청 마감이 11월 26일(목) 18:00로 바뀌었어요.",
                        "12월 근무표 신청 마감이 11월 27일(금) 18:00로 바뀌었어요.",
                        "12월 근무표 신청 마감이 11월 26일(목) 18:00로 바뀌었어요.");
    }

    private static Roster moved(Instant deadline, String changedAt) {
        return ROSTER_ROW.withRequestDeadline(deadline, Instant.parse(changedAt));
    }

    @Test
    void anAskNamesTheCellAndItsAnswerNamesTheMemberToTheOwner() {
        RosterAsk ask = ask("close", RosterFixtures.CASHIER, AskStatus.PENDING);

        PushNotification asked = RosterRequestPushes.askedNotice(ROSTER_ROW, ask, "카페팀");

        assertThat(asked.body()).isEqualTo("카페팀 12월 3일(목) 마감 캐셔를 맡아 줄 수 있나요?");
        assertThat(asked.data())
                .containsOnlyKeys("type", "askId", "rosterId", "teamId")
                .containsEntry("type", "roster_ask")
                .containsEntry("askId", ASK.toString());
        assertThat(RosterRequestPushes.askedNotice(
                                ROSTER_ROW, ask("open", RosterFixtures.BARISTA, AskStatus.PENDING), "카페팀")
                        .body())
                .isEqualTo("카페팀 12월 3일(목) 오픈 바리스타를 맡아 줄 수 있나요?");
        PushNotification accepted =
                RosterRequestPushes.answeredNotice(ROSTER_ROW, ask("close", null, AskStatus.ACCEPTED), "카페팀", "민지");
        assertThat(accepted.body()).isEqualTo("민지님이 12월 3일 마감을 맡기로 했어요.");
        PushNotification declined =
                RosterRequestPushes.answeredNotice(ROSTER_ROW, ask("open", null, AskStatus.DECLINED), "카페팀", "민지");
        assertThat(declined.body()).isEqualTo("민지님이 12월 3일 오픈을 맡기 어렵대요.");
    }

    /** 모임장은 물어본 사람의 물어보기 시트(GET /v1/roster-asks/{askId})를 열 수 없다 — 답 알림은 갈래가 따로다. */
    @Test
    void theOwnersAnswerNoticeHasItsOwnTypeAndCarriesTheAnswer() {
        PushNotification accepted =
                RosterRequestPushes.answeredNotice(ROSTER_ROW, ask("close", null, AskStatus.ACCEPTED), "카페팀", "민지");
        assertThat(accepted.title()).isEqualTo("카페팀");
        assertThat(accepted.data())
                .containsOnlyKeys("type", "rosterId", "teamId", "askId", "status", "date", "shiftId")
                .containsEntry("type", "roster_ask_answered")
                .containsEntry("rosterId", ROSTER.toString())
                .containsEntry("teamId", TEAM.toString())
                .containsEntry("askId", ASK.toString())
                .containsEntry("status", "accepted")
                .as("그 칸의 날과 근무 — roster_swap_no_candidates와 같은 이름")
                .containsEntry("date", "2026-12-03")
                .containsEntry("shiftId", "close");
        assertThat(RosterRequestPushes.answeredNotice(ROSTER_ROW, ask("open", null, AskStatus.DECLINED), "카페팀", "민지")
                        .data())
                .containsEntry("type", "roster_ask_answered")
                .containsEntry("status", "declined")
                .containsEntry("shiftId", "open");
    }

    @Test
    void keysFollowTheContract() {
        assertThat(NotificationKey.rosterRequestsOpened(ROSTER, MINJI).value())
                .isEqualTo("team:roster:" + ROSTER + ":requests-open:" + MINJI);
        assertThat(NotificationKey.rosterRequestsDue(ROSTER, ROSTER_ROW.requestDeadline(), MINJI)
                        .value())
                .isEqualTo("team:roster:" + ROSTER + ":requests-due:2026-11-25T09:00:00Z:" + MINJI);
        assertThat(NotificationKey.rosterRequestsDue(
                        ROSTER, ROSTER_ROW.requestDeadline().plusSeconds(86_400), MINJI))
                .as("마감을 옮기면 새 마감의 알림은 열쇠가 다르다")
                .isNotEqualTo(NotificationKey.rosterRequestsDue(ROSTER, ROSTER_ROW.requestDeadline(), MINJI));
        assertThat(NotificationKey.rosterRequestsReminded(ROSTER, LocalDate.of(2026, 11, 21), MINJI)
                        .value())
                .isEqualTo("team:roster:" + ROSTER + ":requests-remind:2026-11-21:" + MINJI);
        assertThat(NotificationKey.rosterRequestsDeadlineChanged(
                                ROSTER,
                                Instant.parse("2026-11-27T09:00:00.123Z"),
                                Instant.parse("2026-11-21T03:04:05.123456789Z"),
                                MINJI)
                        .value())
                .isEqualTo("team:roster:" + ROSTER
                        + ":requests-deadline:2026-11-27T09:00:00Z:2026-11-21T03:04:05.123456Z:" + MINJI);
        Instant deadline = Instant.parse("2026-11-27T09:00:00Z");
        assertThat(NotificationKey.rosterRequestsDeadlineChanged(
                        ROSTER, deadline, Instant.parse("2026-11-22T00:00:00Z"), MINJI))
                .as("같은 마감에 닿은 다른 바꾸기는 열쇠가 다르다")
                .isNotEqualTo(NotificationKey.rosterRequestsDeadlineChanged(
                        ROSTER, deadline, Instant.parse("2026-11-21T00:00:00Z"), MINJI));
        assertThat(NotificationKey.rosterRun(ROSTER, ASK).value()).isEqualTo("team:roster:" + ROSTER + ":run:" + ASK);
        assertThat(NotificationKey.rosterAsk(ROSTER, ASK).value()).isEqualTo("team:roster:" + ROSTER + ":ask:" + ASK);
        assertThat(NotificationKey.rosterAskAnswered(ROSTER, ASK, "accepted").value())
                .isEqualTo("team:roster:" + ROSTER + ":ask:" + ASK + ":accepted");
    }

    @Test
    void memberNoticesNeverNameAnotherMember() {
        for (PushNotification notice : List.of(
                RosterRequestPushes.openedNotice(ROSTER_ROW, "카페팀"),
                RosterRequestPushes.dueNotice(ROSTER_ROW, "카페팀"),
                RosterRequestPushes.remindedNotice(ROSTER_ROW, "카페팀"),
                RosterRequestPushes.deadlineChangedNotice(ROSTER_ROW, "카페팀"),
                RosterRequestPushes.askedNotice(
                        ROSTER_ROW, ask("open", RosterFixtures.BARISTA, AskStatus.PENDING), "카페팀"))) {
            assertThat(notice.title() + notice.body() + notice.data()).doesNotContain(MINJI.toString());
        }
    }

    private static RosterAsk ask(String shiftId, String positionId, AskStatus status) {
        return new RosterAsk(
                ASK,
                ROSTER,
                MINJI,
                LocalDate.of(2026, 12, 3),
                shiftId,
                positionId,
                status,
                UUID.randomUUID(),
                Instant.EPOCH,
                null);
    }
}
