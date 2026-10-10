package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * <b>차단은 앞으로의 일정만 가르고, 지난 일정·진행 중 일정·제3자의 일정은 건드리지 않는다.</b> "앞으로"의 경계(지금 막 시작함, 1분 뒤 시작함,
 * 하루 종일, 반복 계열), 함께 확정한 일정을 그대로 두기·참석 취소, 새로 만드는 일정의 대상, 공유 일정과 링크를 실제 HTTP로 본다.
 */
class BlockScheduleBoundaryE2ETest extends BlockBoundaryE2ESupport {

    private record Trio(UUID a, UUID b, UUID c, UUID d, JsonNode team, String teamId) {}

    /** C가 모임장, A·B·D가 멤버. */
    private Trio trio() throws Exception {
        UUID a = personWithPhoto("에이");
        UUID b = personWithPhoto("비");
        UUID c = personWithPhoto("씨");
        UUID d = personWithPhoto("디");
        JsonNode team = team(c, "제3자 모임");
        joined(a, team);
        joined(b, team);
        joined(d, team);
        return new Trio(a, b, c, d, team, idOf(team));
    }

    private JsonNode preview(UUID me, UUID them) throws Exception {
        return read(me, "/v1/me/blocks/preview?userId=" + them);
    }

    private static List<String> scheduleIds(JsonNode rows) {
        List<String> ids = new ArrayList<>();
        rows.forEach(row -> ids.add(row.get("scheduleId").asText()));
        return ids;
    }

    @Test
    void onlySchedulesThatHaveNotStartedAreOfferedAndTheRestStayWithBoth() throws Exception {
        Trio t = trio();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        String ongoing = teamSchedule(t.b(), t.teamId(), "진행 중");
        String past = teamSchedule(t.b(), t.teamId(), "지난");
        String soon = teamSchedule(t.b(), t.teamId(), "곧");
        for (String id : List.of(ongoing, past, soon)) {
            attend(t.a(), id);
            attend(t.c(), id);
        }
        moveSchedule(ongoing, now.minusMinutes(1), now.plusHours(1));
        moveSchedule(past, now.minusDays(1), now.minusDays(1).plusHours(2));
        moveSchedule(soon, now.plusMinutes(2), now.plusHours(2));

        assertThat(scheduleIds(preview(t.a(), t.b()).get("theirEvents")))
                .as("1분 전에 시작한 일정은 지난 일정처럼 묻지 않는다, 2분 뒤 시작은 묻는다")
                .containsExactly(soon);
        ResponseEntity<String> notOffered = post(
                "/v1/me/blocks",
                as(t.a()),
                "{\"userId\": \"" + t.b() + "\", \"cancelAttendanceEventIds\": [\"" + ongoing + "\"]}");
        assertThat(notOffered.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(code(notOffered)).isEqualTo("BLOCK_CHOICE_INVALID");

        block(t.a(), t.b(), ", \"cancelAttendanceEventIds\": [\"" + soon + "\"]");

        assertThat(status(t.a(), "/v1/schedules/" + soon)).isEqualTo(HttpStatus.NOT_FOUND);
        for (String kept : List.of(ongoing, past)) {
            assertThat(status(t.a(), "/v1/schedules/" + kept))
                    .as("진행 중·지난 일정은 그대로 남는다")
                    .isEqualTo(HttpStatus.OK);
            assertPeople("a " + kept, teamScheduleRow(t.a(), t.teamId(), kept), seen(t.b(), Seen.BLOCKED_BY_ME));
            assertPeople(
                    "b " + kept, read(t.b(), "/v1/schedules/" + kept + "/team/responses"), seen(t.a(), Seen.NAMELESS));
            assertAllPlain("c " + kept, teamScheduleRow(t.c(), t.teamId(), kept));
        }
        assertThat(teamScheduleIds(t.a(), t.teamId(), "PAST")).contains(past);
        assertThat(teamScheduleRow(t.c(), t.teamId(), soon)
                        .get("participantCount")
                        .asInt())
                .as("A가 빠진 만큼만 준다")
                .isEqualTo(2);
    }

    @Test
    void anAllDayScheduleTodayHasAlreadyStartedButTomorrowsHasNot() throws Exception {
        Trio t = trio();
        java.time.LocalDate today = java.time.LocalDate.now(SEOUL);
        String todayAllDay = teamSchedule(
                t.b(),
                t.teamId(),
                "오늘 하루 종일",
                today.plusDays(2).atStartOfDay(SEOUL).toOffsetDateTime(),
                ", \"allDay\": true");
        String tomorrowAllDay = teamSchedule(
                t.b(),
                t.teamId(),
                "내일 하루 종일",
                today.plusDays(1).atStartOfDay(SEOUL).toOffsetDateTime(),
                ", \"allDay\": true");
        attend(t.a(), todayAllDay);
        attend(t.a(), tomorrowAllDay);
        moveSchedule(
                todayAllDay,
                today.atStartOfDay(SEOUL).toOffsetDateTime(),
                today.plusDays(1).atStartOfDay(SEOUL).toOffsetDateTime());

        assertThat(scheduleIds(preview(t.a(), t.b()).get("theirEvents"))).containsExactly(tomorrowAllDay);
        assertThat(preview(t.a(), t.b()).at("/theirEvents/0/allDay").asBoolean())
                .isTrue();
    }

    @Test
    void theBoundaryIsAnInstantNotAKoreanOrUtcDate() throws Exception {
        Trio t = trio();
        jdbc.update("UPDATE users SET timezone = 'America/Los_Angeles' WHERE id IN (?, ?)", t.a(), t.b());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        String startedAnHourAgo = teamSchedule(t.b(), t.teamId(), "한 시간 전");
        String inAnHour = teamSchedule(t.b(), t.teamId(), "한 시간 뒤");
        attend(t.a(), startedAnHourAgo);
        attend(t.a(), inAnHour);
        moveSchedule(startedAnHourAgo, now.minusHours(1), now.plusHours(3));
        moveSchedule(inAnHour, now.plusHours(1), now.plusHours(3));

        assertThat(scheduleIds(preview(t.a(), t.b()).get("theirEvents")))
                .as("어느 나라 날짜로 보든 이미 시작했으면 지난 것, 아직이면 앞으로의 것")
                .containsExactly(inAnHour);
    }

    @Test
    void aSeriesIsOfferedWhileItHasOccurrencesLeft() throws Exception {
        Trio t = trio();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC).withNano(0).withSecond(0);
        OffsetDateTime firstStart = now.minusDays(14).plusHours(1);
        int weekday = firstStart.atZoneSameInstant(SEOUL).getDayOfWeek().getValue() % 7;
        String weekly = ", \"recurrence\": \"WEEKLY\", \"recurrenceWeekdays\": [" + weekday + "]";
        String bounded = teamSchedule(
                t.b(),
                t.teamId(),
                "3회 남은 계열",
                firstStart.plusDays(14),
                weekly + ", \"recurrenceEndAt\": \"" + now.plusDays(20) + "\"");
        String endless = teamSchedule(t.b(), t.teamId(), "끝없는 계열", firstStart.plusDays(14), weekly);
        String finished = teamSchedule(
                t.b(),
                t.teamId(),
                "끝난 계열",
                firstStart.plusDays(14),
                weekly + ", \"recurrenceEndAt\": \"" + now.plusDays(20) + "\"");
        for (String id : List.of(bounded, endless, finished)) {
            attend(t.a(), id);
            moveSchedule(id, firstStart, firstStart.plusHours(1));
        }
        jdbc.update("UPDATE schedules SET recurrence_end_at = ? WHERE id = ?::uuid", now.minusDays(2), finished);

        JsonNode theirs = preview(t.a(), t.b()).get("theirEvents");

        assertThat(scheduleIds(theirs)).containsExactlyInAnyOrder(bounded, endless);
        for (JsonNode row : theirs) {
            assertThat(row.get("recurring").asBoolean()).isTrue();
            JsonNode schedule =
                    read(t.a(), "/v1/schedules/" + row.get("scheduleId").asText());
            assertThat(row.get("recurrence").asText()).isEqualTo("WEEKLY");
            assertThat(row.get("recurrenceWeekdays")).as("일정 응답과 같은 요일").isEqualTo(schedule.get("recurrenceWeekdays"));
            assertThat(row.get("timezone").asText()).isEqualTo("Asia/Seoul");
            assertThat(row.get("recurrenceEndAt").isNull())
                    .isEqualTo(schedule.get("recurrenceEndAt").isNull());
            assertThat(OffsetDateTime.parse(row.get("nextStartAt").asText()))
                    .as("지난 회차가 아니라 다음 회차")
                    .isAfter(now);
            if (row.get("scheduleId").asText().equals(bounded)) {
                assertThat(row.get("remainingCount").asInt()).isEqualTo(3);
            } else {
                assertThat(row.get("remainingCount").isNull()).isTrue();
            }
        }
    }

    @Test
    void keepingCancellingAndNeverJoiningEachEndUpWhereTheyShould() throws Exception {
        Trio t = trio();
        String keep = teamSchedule(t.b(), t.teamId(), "그대로 둘 일정");
        String cancel = teamSchedule(t.b(), t.teamId(), "취소할 일정");
        String applied = teamSchedule(
                t.b(),
                t.teamId(),
                "신청한 일정",
                inDays(3),
                ", \"audience\": \"SELECTED\", \"targetUserIds\": [\"" + t.c() + "\"], \"applyOpen\": true");
        String never = teamSchedule(t.b(), t.teamId(), "참석 안 한 일정");
        attend(t.a(), keep);
        attend(t.a(), cancel);
        attend(t.c(), keep);
        attend(t.c(), cancel);
        apply(t.a(), applied);
        apply(t.d(), applied);
        int cancelCountBefore = teamScheduleRow(t.c(), t.teamId(), cancel)
                .get("participantCount")
                .asInt();
        pushes.clear();

        block(t.a(), t.b(), ", \"cancelAttendanceEventIds\": [\"" + cancel + "\"]");

        assertThat(status(t.a(), "/v1/schedules/" + keep)).isEqualTo(HttpStatus.OK);
        assertThat(status(t.b(), "/v1/schedules/" + keep)).isEqualTo(HttpStatus.OK);
        JsonNode keptForA = teamScheduleRow(t.a(), t.teamId(), keep);
        assertThat(keptForA.get("creatorBlocked").asBoolean()).isTrue();
        assertThat(keptForA.get("creatorName").isNull()).isTrue();
        assertPeople(
                "b responses", read(t.b(), "/v1/schedules/" + keep + "/team/responses"), seen(t.a(), Seen.NAMELESS));
        assertAllPlain("c keep", teamScheduleRow(t.c(), t.teamId(), keep));
        assertThat(keptForA.get("participantCount").asInt())
                .isEqualTo(teamScheduleRow(t.c(), t.teamId(), keep)
                        .get("participantCount")
                        .asInt());

        assertThat(status(t.a(), "/v1/schedules/" + cancel)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(t.c(), "/v1/schedules/" + cancel)).isEqualTo(HttpStatus.OK);
        assertThat(teamScheduleRow(t.c(), t.teamId(), cancel)
                        .get("participantCount")
                        .asInt())
                .isEqualTo(cancelCountBefore - 1);
        assertThat(rowsOf(read(t.b(), "/v1/schedules/" + cancel + "/team/responses"), t.a()))
                .as("취소한 A는 B의 답 현황 어디에도 없다")
                .isEmpty();

        assertThat(status(t.a(), "/v1/schedules/" + applied)).isEqualTo(HttpStatus.NOT_FOUND);
        JsonNode applications = read(t.b(), "/v1/schedules/" + applied + "/team/applications");
        assertThat(rowsOf(applications, t.a())).as("A의 신청은 조용히 빠진다").isEmpty();
        assertThat(rowsOf(applications, t.d()))
                .as("다른 사람의 신청은 그대로")
                .singleElement()
                .satisfies(row -> assertThat(row.get("name").asText()).isEqualTo(nicknameOf(t.d())));

        assertThat(status(t.a(), "/v1/schedules/" + never)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(teamScheduleIds(t.a(), t.teamId(), "UPCOMING")).containsExactly(keep);
        assertThat(teamScheduleIds(t.d(), t.teamId(), "UPCOMING")).contains(keep, cancel, never);
        awaitStaysFalse(
                Duration.ofMillis(500), () -> !pushes.deliveriesTo(t.b()).isEmpty());
    }

    @Test
    void newWholeTeamSchedulesSkipOnlyThePair() throws Exception {
        Trio t = trio();
        block(t.a(), t.b());

        String byB = teamSchedule(t.b(), t.teamId(), "비가 만든 새 일정");
        String byC = teamSchedule(t.c(), t.teamId(), "씨가 만든 새 일정");
        String byA = teamSchedule(t.a(), t.teamId(), "에이가 만든 새 일정");

        assertThat(asked(byB)).containsExactlyInAnyOrder(t.c(), t.d());
        assertThat(asked(byC)).containsExactlyInAnyOrder(t.a(), t.b(), t.d());
        assertThat(asked(byA)).containsExactlyInAnyOrder(t.c(), t.d());
        assertThat(teamScheduleIds(t.c(), t.teamId(), "UPCOMING")).contains(byA, byB, byC);
        assertThat(teamScheduleIds(t.d(), t.teamId(), "UPCOMING")).contains(byA, byB, byC);
        assertThat(teamScheduleIds(t.a(), t.teamId(), "UPCOMING"))
                .contains(byA, byC)
                .doesNotContain(byB);
        assertThat(teamScheduleIds(t.b(), t.teamId(), "UPCOMING"))
                .contains(byB, byC)
                .doesNotContain(byA);
        assertAllPlain("d", teamScheduleRow(t.d(), t.teamId(), byA));
    }

    private List<UUID> asked(String scheduleId) {
        return jdbc.queryForList(
                "SELECT user_id FROM team_schedule_requests WHERE schedule_id = ?::uuid", UUID.class, scheduleId);
    }

    @Test
    void sharedSchedulesFollowTheSameRulesAndLinksOnlyCloseForThePair() throws Exception {
        UUID a = personWithPhoto("에이");
        UUID b = personWithPhoto("비");
        UUID c = personWithPhoto("씨");
        UUID d = personWithPhoto("디");
        String together = personalSchedule(b, "함께하던 공유 일정");
        String togetherLink = shareLink(b, together);
        String notYet = personalSchedule(b, "아직 안 들어간 공유 일정");
        String notYetLink = shareLink(b, notYet);
        String mine = personalSchedule(a, "에이 공유 일정");
        String mineLink = shareLink(a, mine);
        assertThat(acceptLink(a, togetherLink).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(acceptLink(c, togetherLink).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(scheduleIds(preview(a, b).get("theirEvents")))
                .as("공유 일정도 함께하는 앞으로의 일정으로 묻는다")
                .containsExactly(together);

        block(a, b);

        assertThat(status(a, "/v1/schedules/" + together))
                .as("그대로 두면 이미 함께하던 일정은 남는다")
                .isEqualTo(HttpStatus.OK);
        assertThat(resolveLink(a, togetherLink).getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode detail = read(a, "/v1/schedules/" + together);
        assertThat(detail.at("/sharing/ownerBlocked").asBoolean()).isTrue();
        assertThat(detail.at("/sharing/ownerName").isNull()).isTrue();
        JsonNode received = read(a, "/v1/me/sharing?side=RECEIVED&limit=50");
        assertThat(received.at("/content/0/ownerBlocked").asBoolean()).isTrue();
        assertPeople("a sharing", read(a, "/v1/schedules/" + together + "/sharing"), seen(b, Seen.BLOCKED_BY_ME));
        assertAllPlain("c sharing", read(c, "/v1/schedules/" + together + "/sharing"));
        JsonNode forC = read(c, "/v1/schedules/" + together);
        assertThat(forC.at("/sharing/ownerBlocked").asBoolean()).isFalse();
        assertThat(forC.at("/sharing/ownerName").asText()).isEqualTo(nicknameOf(b));

        for (ResponseEntity<String> closed : List.of(
                resolveLink(a, notYetLink),
                acceptLink(a, notYetLink),
                resolveLink(b, mineLink),
                acceptLink(b, mineLink))) {
            assertThat(closed.getStatusCode()).as("둘 사이의 새 링크는 지운 일정처럼").isEqualTo(HttpStatus.NOT_FOUND);
        }
        assertThat(resolveLink(c, notYetLink).getStatusCode())
                .as("제3자가 같은 링크를 열면 정상")
                .isEqualTo(HttpStatus.OK);
        assertThat(acceptLink(d, notYetLink).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(acceptLink(c, mineLink).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void cancellingASharedScheduleRemovesOnlyMyAttendance() throws Exception {
        UUID a = personWithPhoto("에이");
        UUID b = personWithPhoto("비");
        UUID c = personWithPhoto("씨");
        String together = personalSchedule(b, "함께하던 공유 일정");
        String link = shareLink(b, together);
        acceptLink(a, link);
        acceptLink(c, link);

        block(a, b, ", \"cancelAttendanceEventIds\": [\"" + together + "\"]");

        assertThat(status(a, "/v1/schedules/" + together)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resolveLink(a, link).getStatusCode()).as("빠진 뒤에는 링크도 닫힌다").isEqualTo(HttpStatus.NOT_FOUND);
        JsonNode sharing = read(b, "/v1/schedules/" + together + "/sharing");
        assertThat(rowsOf(sharing, a)).isEmpty();
        assertThat(rowsOf(sharing, c)).hasSize(1);
        assertThat(status(c, "/v1/schedules/" + together)).isEqualTo(HttpStatus.OK);
    }

    /**
     * <b>알려진 한계를 적어 둔다.</b> 반복 계열의 참석을 취소하면 지난 회차까지 내 달력에서 사라진다 — 함께하는 사람 줄이 계열 하나에 하나뿐이라
     * "다음 회차부터 빠지기"를 담을 자리가 없다. 계열을 둘로 쪼개면 만든 사람과 제3자의 일정까지 바뀌므로 그렇게 하지 않았다. 이 시험이 깨지면
     * 지난 회차가 남게 된 것이니 기대를 바꾼다.
     */
    @Test
    void cancellingASeriesTodayAlsoTakesItsPastOccurrencesOffMyCalendar() throws Exception {
        Trio t = trio();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC).withNano(0).withSecond(0);
        OffsetDateTime firstStart = now.minusDays(14).plusHours(1);
        int weekday = firstStart.atZoneSameInstant(SEOUL).getDayOfWeek().getValue() % 7;
        String series = teamSchedule(
                t.b(),
                t.teamId(),
                "매주 러닝",
                firstStart.plusDays(14),
                ", \"recurrence\": \"WEEKLY\", \"recurrenceWeekdays\": [" + weekday + "]");
        attend(t.a(), series);
        attend(t.c(), series);
        moveSchedule(series, firstStart, firstStart.plusHours(1));
        String pastWindow = "/v1/schedules/occurrences?from=" + instant(now.minusDays(15)) + "&to=" + instant(now);
        assertThat(read(t.a(), pastWindow).toString()).contains(series);

        block(t.a(), t.b(), ", \"cancelAttendanceEventIds\": [\"" + series + "\"]");

        assertThat(read(t.a(), pastWindow).toString())
                .as("지난 회차도 함께 사라진다 — 고치지 못한 한계")
                .doesNotContain(series);
        assertThat(read(t.c(), pastWindow).toString()).as("제3자의 달력은 그대로").contains(series);
    }

    private static String instant(OffsetDateTime at) {
        return at.toInstant().toString();
    }
}
