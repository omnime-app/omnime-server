package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind.APPLY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind.INVITE;
import static com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind.RECONFIRM;
import static com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus.ACCEPTED;
import static com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus.CANCELED;
import static com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus.DECLINED;
import static com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus.EXPIRED;
import static com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus.PENDING;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 내 자리 표(설계 3절)를 그대로 옮긴 시험. 줄마다 누구인지와 어떤 기록을 가졌는지에서 자리 하나(또는 보이지 않음)가 나온다. */
class MyPlaceTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final UUID SCHEDULE = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final Optional<TeamMemberRole> OUTSIDER = Optional.empty();
    private static final Optional<TeamMemberRole> MEMBER = Optional.of(TeamMemberRole.MEMBER);
    private static final Optional<TeamMemberRole> LEADER = Optional.of(TeamMemberRole.OWNER);
    private static final boolean OPEN = true;
    private static final boolean CLOSED = false;

    static Stream<Arguments> table() {
        return Stream.of(
                // 일정 주인·멤버는 기록·모임 자리와 상관없이 정해진다.
                row("주인", true, false, OUTSIDER, CLOSED, List.of(), MyPlace.CREATOR),
                row("주인(모임장)", true, false, LEADER, OPEN, List.of(), MyPlace.CREATOR),
                row("멤버", false, true, MEMBER, CLOSED, List.of(), MyPlace.PARTICIPANT),
                row("멤버 + 다시 묻기", false, true, MEMBER, OPEN, List.of(req(RECONFIRM, PENDING)), MyPlace.PARTICIPANT),
                // 모임 밖 사람은 기록이 남아 있어도 보이지 않는다.
                row("모임 밖", false, false, OUTSIDER, OPEN, List.of(), null),
                row("모임 밖 + 요청 기다림", false, false, OUTSIDER, OPEN, List.of(req(INVITE, PENDING)), null),
                // 참여 요청.
                row("요청 기다림", false, false, MEMBER, CLOSED, List.of(req(INVITE, PENDING)), MyPlace.INVITED),
                row("요청 기다림(모임장)", false, false, LEADER, CLOSED, List.of(req(INVITE, PENDING)), MyPlace.INVITED),
                row("요청 거절", false, false, MEMBER, CLOSED, List.of(req(INVITE, DECLINED)), MyPlace.DECLINED),
                row("요청 만료", false, false, MEMBER, OPEN, List.of(req(INVITE, EXPIRED)), MyPlace.DECLINED),
                row("요청 받고 나감, 신청 받음", false, false, MEMBER, OPEN, List.of(req(INVITE, ACCEPTED)), MyPlace.CAN_APPLY),
                row("요청 받고 나감, 신청 안 받음", false, false, MEMBER, CLOSED, List.of(req(INVITE, ACCEPTED)), null),
                row("요청 취소, 신청 받음", false, false, MEMBER, OPEN, List.of(req(INVITE, CANCELED)), MyPlace.CAN_APPLY),
                // 참여 신청.
                row("신청 기다림", false, false, MEMBER, OPEN, List.of(req(APPLY, PENDING)), MyPlace.APPLIED),
                row("신청 거절", false, false, MEMBER, OPEN, List.of(req(APPLY, DECLINED)), MyPlace.APPLY_DECLINED),
                row("신청 거절(모임장)", false, false, LEADER, OPEN, List.of(req(APPLY, DECLINED)), MyPlace.APPLY_DECLINED),
                row("신청 취소", false, false, MEMBER, OPEN, List.of(req(APPLY, CANCELED)), MyPlace.CAN_APPLY),
                row("신청 만료", false, false, MEMBER, OPEN, List.of(req(APPLY, EXPIRED)), MyPlace.CAN_APPLY),
                row("신청 받고 나감", false, false, MEMBER, OPEN, List.of(req(APPLY, ACCEPTED)), MyPlace.CAN_APPLY),
                row(
                        "요청 취소 뒤 신청",
                        false,
                        false,
                        MEMBER,
                        OPEN,
                        List.of(req(INVITE, CANCELED), req(APPLY, PENDING)),
                        MyPlace.APPLIED),
                // 기록 없음.
                row("기록 없음, 신청 받음", false, false, MEMBER, OPEN, List.of(), MyPlace.CAN_APPLY),
                row("기록 없음, 신청 받음(모임장)", false, false, LEADER, OPEN, List.of(), MyPlace.CAN_APPLY),
                row("기록 없음, 신청 안 받음(모임장)", false, false, LEADER, CLOSED, List.of(), MyPlace.VIEW_ONLY),
                row("기록 없음, 신청 안 받음", false, false, MEMBER, CLOSED, List.of(), null),
                // 다시 묻기는 자리를 정하지 않는다.
                row("다시 묻기만 남음", false, false, MEMBER, CLOSED, List.of(req(RECONFIRM, PENDING)), null));
    }

    /** 멤버 모두의 일정(기념일) — 요청·신청이 없고, 참여자가 아닌 멤버은 스스로 뺀 사람이다. */
    static Stream<Arguments> wholeTeamTable() {
        return Stream.of(
                row("기념일 주인", true, false, MEMBER, OPEN, List.of(), MyPlace.CREATOR),
                row("기념일 참여자", false, true, MEMBER, OPEN, List.of(), MyPlace.PARTICIPANT),
                row("기념일을 뺀 멤버", false, false, MEMBER, OPEN, List.of(req(INVITE, CANCELED)), MyPlace.REMOVED),
                row("기념일을 뺀 모임장", false, false, LEADER, OPEN, List.of(req(INVITE, CANCELED)), MyPlace.REMOVED),
                row("기념일, 기록 없는 멤버", false, false, MEMBER, OPEN, List.of(), MyPlace.REMOVED),
                row("기념일, 모임 밖", false, false, OUTSIDER, OPEN, List.of(req(INVITE, CANCELED)), null));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("wholeTeamTable")
    void decidesTheWholeTeamPlaceFromItsTable(
            String who,
            boolean owner,
            boolean member,
            Optional<TeamMemberRole> teamRole,
            boolean applyOpen,
            List<TeamScheduleRequest> requests,
            MyPlace expected) {
        assertThat(MyPlace.decide(owner, member, teamRole, applyOpen, requests, true))
                .isEqualTo(Optional.ofNullable(expected));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("table")
    void decidesThePlaceFromTheTable(
            String who,
            boolean owner,
            boolean member,
            Optional<TeamMemberRole> teamRole,
            boolean applyOpen,
            List<TeamScheduleRequest> requests,
            MyPlace expected) {
        assertThat(MyPlace.decide(owner, member, teamRole, applyOpen, requests))
                .isEqualTo(Optional.ofNullable(expected));
    }

    /** 표가 모든 자리를 한 번 이상 지난다 — 자리를 더하고 표를 잊으면 여기서 깨진다. */
    @Test
    void theTableCoversEveryPlace() {
        List<Object> covered = Stream.concat(table(), wholeTeamTable())
                .map(arguments -> arguments.get()[6])
                .distinct()
                .toList();

        assertThat(covered).containsAll(Arrays.asList(MyPlace.values())).contains((Object) null);
    }

    @Test
    void onlyTheCreatorAndParticipantsHaveItInTheirCalendar() {
        assertThat(Arrays.stream(MyPlace.values()).filter(MyPlace::inCalendar))
                .containsExactlyInAnyOrder(MyPlace.CREATOR, MyPlace.PARTICIPANT);
    }

    /** 기다리는 다시 묻기만 모은다 — 계열 질문은 깃발로, 회차 질문은 날짜로(이른 차례). */
    @Test
    void summarisesOnlyPendingReconfirmations() {
        LocalDate first = LocalDate.parse("2026-10-07");
        LocalDate second = LocalDate.parse("2026-10-14");
        List<TeamScheduleRequest> requests = List.of(
                reconfirm(second, PENDING),
                reconfirm(first, PENDING),
                reconfirm(LocalDate.parse("2026-10-21"), DECLINED),
                reconfirm(null, EXPIRED),
                req(INVITE, PENDING));

        Reconfirm summary = Reconfirm.of(requests);

        assertThat(summary.series()).isFalse();
        assertThat(summary.occurrenceDates()).containsExactly(first, second);
        assertThat(Reconfirm.of(List.of(reconfirm(null, PENDING)))).isEqualTo(new Reconfirm(true, List.of()));
        assertThat(Reconfirm.of(List.of(req(APPLY, PENDING))).isEmpty()).isTrue();
    }

    private static Arguments row(
            String who,
            boolean owner,
            boolean member,
            Optional<TeamMemberRole> teamRole,
            boolean applyOpen,
            List<TeamScheduleRequest> requests,
            MyPlace expected) {
        return Arguments.of(who, owner, member, teamRole, applyOpen, requests, expected);
    }

    private static TeamScheduleRequest req(TeamRequestKind kind, TeamRequestStatus status) {
        return withStatus(TeamScheduleRequest.pending(SCHEDULE, USER, kind, null, NOW), status);
    }

    private static TeamScheduleRequest reconfirm(LocalDate occurrenceDate, TeamRequestStatus status) {
        return withStatus(TeamScheduleRequest.pending(SCHEDULE, USER, RECONFIRM, occurrenceDate, NOW), status);
    }

    private static TeamScheduleRequest withStatus(TeamScheduleRequest pending, TeamRequestStatus status) {
        return status == PENDING ? pending : pending.decided(status, USER, NOW);
    }
}
