package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.roster.publish.RosterAnnouncement;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
import com.jaeychoi.omnime.domain.roster.publish.ShiftDayChange;

/** 근무표 알림 문구(화면 5·6절)와 중복 막기 열쇠. */
class RosterPushesTest {

    private static final UUID ROSTER = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
    private static final UUID TEAM = UUID.randomUUID();
    private static final UUID MINJI = UUID.fromString("00000000-0000-0000-0000-0000000000bb");

    @Test
    void thePublishedNoticeSaysHowManyDaysIWork() {
        PushNotification notice = noticeOf(new RosterNotice(MINJI, RosterNotice.Kind.PUBLISHED, 20, List.of()));

        assertThat(notice.title()).isEqualTo("카페팀");
        assertThat(notice.body()).isEqualTo("카페팀 12월 근무표가 올라왔어요. 내 근무는 20일이에요.");
        assertThat(notice.data())
                .containsEntry("type", "roster_published")
                .containsEntry("rosterId", ROSTER.toString())
                .containsEntry("teamId", TEAM.toString());
    }

    @Test
    void noShiftsMeansOnlyTheFirstSentence() {
        assertThat(noticeOf(new RosterNotice(MINJI, RosterNotice.Kind.PUBLISHED, 0, List.of()))
                        .body())
                .isEqualTo("카페팀 12월 근무표가 올라왔어요.");
    }

    @Test
    void oneChangedDayIsSpelledOutAndSeveralAreCounted() {
        ShiftDayChange saturday = new ShiftDayChange(LocalDate.of(2026, 12, 12), List.of("오픈"), List.of("마감"));
        ShiftDayChange dayOff = new ShiftDayChange(LocalDate.of(2026, 12, 13), List.of(), List.of("오픈"));

        assertThat(noticeOf(new RosterNotice(MINJI, RosterNotice.Kind.CHANGED, 0, List.of(saturday)))
                        .body())
                .isEqualTo("카페팀 근무가 바뀌었어요. 12월 12일(토) 오픈 → 마감.");
        assertThat(noticeOf(new RosterNotice(MINJI, RosterNotice.Kind.CHANGED, 0, List.of(dayOff)))
                        .body())
                .isEqualTo("카페팀 근무가 바뀌었어요. 12월 13일(일) 쉬는 날 → 오픈.");
        assertThat(noticeOf(new RosterNotice(MINJI, RosterNotice.Kind.CHANGED, 0, List.of(saturday, dayOff, saturday)))
                        .body())
                .isEqualTo("카페팀 근무 3개가 바뀌었어요.");
    }

    @Test
    void theRemovedNoticeSaysTheShiftsGoAway() {
        assertThat(noticeOf(new RosterNotice(MINJI, RosterNotice.Kind.REMOVED, 0, List.of()))
                        .body())
                .isEqualTo("카페팀 12월 근무표에서 빠졌어요. 배정된 근무가 캘린더에서 사라져요.");
    }

    /**
     * 근무표 알림은 받는 사람 자신의 근무만 말한다 — 다른 멤버를 이름으로도 id로도 싣지 않는다. 그래서 차단 관계인 두 사람이 같은 근무표에
     * 있어도 서로의 알림에 상대가 드러나지 않는다(2026-10-30). 모임장이 보낸 알림은 {@code sendFrom}이 차단 관계면 거른다.
     */
    @Test
    void aNoticeNeverNamesAnotherMember() {
        UUID seoyeon = UUID.fromString("00000000-0000-0000-0000-0000000000cc");
        ShiftDayChange swapped = new ShiftDayChange(LocalDate.of(2026, 12, 12), List.of("오픈"), List.of("마감"));
        for (RosterNotice.Kind kind : RosterNotice.Kind.values()) {
            PushNotification notice = noticeOf(new RosterNotice(MINJI, kind, 3, List.of(swapped)));

            assertThat(notice.data()).containsOnlyKeys("type", "rosterId", "teamId");
            assertThat(notice.title() + notice.body() + notice.data())
                    .doesNotContain(seoyeon.toString())
                    .doesNotContain(MINJI.toString());
        }
    }

    @Test
    void theRemovalNoticeHasItsOwnKeySoALaterPublishInTheSameRevisionStillArrives() {
        assertThat(NotificationKey.rosterRemoved(ROSTER, 3, MINJI).value())
                .isEqualTo("team:roster:" + ROSTER + ":rev:3:removed:" + MINJI)
                .isNotEqualTo(NotificationKey.roster(ROSTER, 3, MINJI).value());
    }

    @Test
    void tellsTheOwnerWhenAMemberLeftWithEmptyShifts() {
        PushNotification notice = RosterPushes.memberLeftNotice(
                new com.jaeychoi.omnime.domain.roster.publish.RosterMemberLeft(ROSTER, TEAM, "12월 근무표", MINJI, 3),
                "카페팀",
                "민지");

        assertThat(notice.title()).isEqualTo("카페팀");
        assertThat(notice.body()).isEqualTo("카페팀 12월 근무표: 민지님이 모임을 나가 빈 근무 3개가 생겼어요.");
        assertThat(notice.data()).containsEntry("type", "roster_member_left");
        assertThat(NotificationKey.rosterMemberLeft(ROSTER, MINJI).value())
                .isEqualTo("team:roster:" + ROSTER + ":left:" + MINJI);
    }

    @Test
    void theConvertedNoticeCountsMyAddedShiftsAndOpensLikeThePublishedOne() {
        UUID member = UUID.fromString("00000000-0000-0000-0000-0000000000dd");
        PushNotification notice = RosterPushes.convertedNotice(
                new com.jaeychoi.omnime.domain.roster.publish.RosterGuestConverted(
                        ROSTER, TEAM, "12월 근무표", member, MINJI, 9),
                "카페팀");

        assertThat(notice.title()).isEqualTo("카페팀");
        assertThat(notice.body()).isEqualTo("‘카페팀’ 12월 근무표에 내 근무 9개가 추가됐어요.");
        assertThat(notice.data())
                .as("여는 곳은 올라왔어요와 같다")
                .isEqualTo(noticeOf(new RosterNotice(MINJI, RosterNotice.Kind.PUBLISHED, 9, List.of()))
                        .data());
        assertThat(NotificationKey.rosterConverted(ROSTER, member).value())
                .as("근무표 × 근무 멤버 하나에 한 통")
                .isEqualTo("team:roster:" + ROSTER + ":converted:" + member);
    }

    @Test
    void oneKeyPerRosterRevisionAndPerson() {
        assertThat(NotificationKey.roster(ROSTER, 3, MINJI).value())
                .isEqualTo("team:roster:" + ROSTER + ":rev:3:" + MINJI);
    }

    private static PushNotification noticeOf(RosterNotice notice) {
        return RosterPushes.noticeOf(
                new RosterAnnouncement(ROSTER, TEAM, "12월 근무표", 2, UUID.randomUUID(), List.of(notice)), "카페팀", notice);
    }
}
