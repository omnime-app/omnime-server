package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.AskShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.overtime.RecordShiftOvertime;

/**
 * 근무표 게시가 실제 저장소·일정·알림을 지나 닿는 모습(근무표 서버 설계 4·6절). 칸 하나 = 그 멤버의 모임 일정 하나이고 일정 응답의
 * {@code team.shift}가 근무를 말한다. 근무는 모임 일정 목록에 들지 않고 앱에서 고치거나 지울 수 없다. 다시 게시하면 차이만 반영되고, 근무표를
 * 지우면 근무도 지워진다. 모임을 떠나면 그 사람의 근무는 지워진다.
 */
class RosterPublishE2ETest extends BlockBoundaryE2ESupport {

    private final LocalDate start = LocalDate.now(SEOUL).plusDays(7);

    @Autowired
    private RecordShiftOvertime recordOvertime;

    @Autowired
    private AskShiftOvertimes askOvertimes;

    @Test
    void publishingPutsEachShiftOnlyOnItsMembersCalendarAndRepublishingAppliesTheDifference() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        UUID seoyeon = person("서연");
        UUID outsider = person("근무 안 함");
        JsonNode team = team(owner, "카페팀");
        for (UUID member : List.of(minji, seoyeon, outsider)) {
            joined(member, team);
        }
        String rosterId = roster(owner, idOf(team), List.of(minji, seoyeon));
        assertThat(post("/v1/rosters/" + rosterId + "/start", as(owner), "{}").getStatusCode())
                .isEqualTo(HttpStatus.OK);
        paint(owner, rosterId, minji, start, "open");
        paint(owner, rosterId, seoyeon, start.plusDays(1), "open");

        ResponseEntity<String> unconfirmed = publish(owner, rosterId, null);
        assertThat(unconfirmed.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(unconfirmed)).isEqualTo("ROSTER_WARNINGS_UNCONFIRMED");
        int open = json.readTree(unconfirmed.getBody())
                .get("details")
                .get(0)
                .get("openWarnings")
                .asInt();
        ResponseEntity<String> published = publish(owner, rosterId, open);
        assertThat(published.getStatusCode()).as(published.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(published.getBody()).get("createdShifts").asInt())
                .isEqualTo(2);

        JsonNode minjiShift = onlyShift(minji);
        assertThat(minjiShift.get("title").asText()).isEqualTo("오픈 · 바리스타");
        assertThat(minjiShift.at("/team/categoryType").asText()).isEqualTo("PLAIN");
        assertThat(minjiShift.at("/team/shift/code").asText()).isEqualTo("D");
        assertThat(minjiShift.at("/team/shift/positionName").asText()).isEqualTo("바리스타");
        assertThat(minjiShift.at("/team/shift/rosterId").asText()).isEqualTo(rosterId);
        assertThat(minjiShift.at("/team/shift/rosterTitle").asText()).isEqualTo("12월 근무표");
        assertThat(minjiShift.at("/team/shift/breakMinutes").asInt())
                .as("근무 규칙의 휴게 — 앱의 근무 시간 합계 재료")
                .isEqualTo(60);
        assertThat(OffsetDateTime.parse(minjiShift.get("startAt").asText()))
                .isEqualTo(start.atTime(7, 0).atZone(SEOUL).toOffsetDateTime());
        String minjiShiftId = minjiShift.get("id").asText();
        assertThat(shiftsOf(owner)).as("모임장의 캘린더에 모두의 근무가 쌓이지 않는다").isEmpty();
        assertThat(shiftsOf(outsider)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_cells WHERE roster_id = ?::uuid AND retired_at IS NULL"
                                + " AND schedule_id IS NOT NULL",
                        Integer.class,
                        rosterId))
                .isEqualTo(2);

        for (UUID viewer : List.of(owner, minji, outsider)) {
            assertThat(teamScheduleIds(viewer, idOf(team), "UPCOMING")).doesNotContain(minjiShiftId);
        }
        assertThat(code(delete("/v1/schedules/" + minjiShiftId, as(minji)))).isEqualTo("SCHEDULE_READ_ONLY");
        assertThat(code(send(minji, HttpMethod.PATCH, "/v1/schedules/" + minjiShiftId, "{\"title\": \"내 맘대로\"}")))
                .isEqualTo("SCHEDULE_READ_ONLY");
        ResponseEntity<String> reminded =
                send(minji, HttpMethod.PATCH, "/v1/schedules/" + minjiShiftId, "{\"reminderMinutesBeforeList\": [60]}");
        assertThat(reminded.getStatusCode()).as(reminded.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(reminded.getBody()).get("title").asText()).isEqualTo("오픈 · 바리스타");
        assertThat(status(outsider, "/v1/schedules/" + minjiShiftId)).isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<String> shared = post("/v1/schedules/" + minjiShiftId + "/share-links", as(minji), "{}");
        assertThat(shared.getStatusCode().is4xxClientError())
                .as(shared.getBody())
                .isTrue();
        assertThat(code(shared)).isIn("SCHEDULE_READ_ONLY", "TEAM_SCHEDULE_NOT_SHAREABLE");
        ResponseEntity<String> checked =
                send(minji, HttpMethod.PUT, "/v1/schedules/" + minjiShiftId + "/completions/" + start, "{}");
        assertThat(checked.getStatusCode().value()).as(checked.getBody()).isEqualTo(403);
        assertThat(code(checked)).isEqualTo("SCHEDULE_READ_ONLY");
        ResponseEntity<String> split = post(
                "/v1/schedules/" + minjiShiftId + "/occurrences/" + start + "/split",
                as(minji),
                "{\"title\": \"쪼갬\", \"timezone\": \"Asia/Seoul\"}");
        assertThat(split.getStatusCode().value()).as(split.getBody()).isEqualTo(403);
        assertThat(code(split)).isEqualTo("SCHEDULE_READ_ONLY");
        assertThat(status(outsider, "/v1/rosters/" + rosterId + "/published")).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(read(outsider, "/v1/teams/" + idOf(team) + "/roster-cards")
                        .get("cards")
                        .size())
                .isZero();
        assertThat(read(minji, "/v1/teams/" + idOf(team) + "/roster-cards")
                        .at("/cards/0/myNext/code")
                        .asText())
                .isEqualTo("D");
        awaitUntil(Duration.ofSeconds(5), () -> !rosterPushesTo(minji).isEmpty());
        assertThat(rosterPushesTo(minji)).singleElement().isEqualTo("카페팀 12월 근무표가 올라왔어요. 내 근무는 1일이에요.");
        assertThat(rosterPushesTo(seoyeon)).hasSize(1);
        assertThat(rosterPushesTo(owner)).isEmpty();
        assertThat(rosterPushesTo(outsider)).isEmpty();

        pushes.clear();
        paint(owner, rosterId, minji, start, "close");
        ResponseEntity<String> again = publish(owner, rosterId, openWarnings(owner, rosterId));
        assertThat(again.getStatusCode()).as(again.getBody()).isEqualTo(HttpStatus.OK);

        assertThat(jdbc.queryForObject(
                        "SELECT deleted_via FROM schedules WHERE id = ?::uuid", String.class, minjiShiftId))
                .isEqualTo("ROSTER");
        assertThat(onlyShift(minji).at("/team/shift/code").asText()).isEqualTo("E");
        awaitUntil(Duration.ofSeconds(5), () -> !pushes.deliveriesTo(minji).isEmpty());
        assertThat(pushes.deliveriesTo(minji).getFirst().notification().body()).contains("오픈 → 마감");
        awaitStaysFalse(
                Duration.ofMillis(300), () -> !pushes.deliveriesTo(seoyeon).isEmpty());

        assertThat(delete("/v1/rosters/" + rosterId, as(owner)).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(shiftsOf(minji)).isEmpty();
        assertThat(shiftsOf(seoyeon)).isEmpty();
    }

    @Test
    void onlyTheAssignedMemberKeepsAndSeesOvertimeOnATeamShift() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        UUID seoyeon = person("서연");
        JsonNode team = team(owner, "카페팀");
        joined(minji, team);
        joined(seoyeon, team);
        String rosterId = roster(owner, idOf(team), List.of(minji, seoyeon));
        post("/v1/rosters/" + rosterId + "/start", as(owner), "{}");
        paint(owner, rosterId, minji, start, "open");
        assertThat(publish(owner, rosterId, openWarnings(owner, rosterId)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        UUID shiftId = UUID.fromString(onlyShift(minji).get("id").asText());
        ShiftOvertime twoHours = new ShiftOvertime(120, ShiftOvertime.Side.AFTER, "마감 정리");

        assertThatThrownBy(() -> recordOvertime.record(owner, shiftId, twoHours))
                .as("모임장은 멤버의 근무에 연장을 남기지 못한다")
                .isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> recordOvertime.record(seoyeon, shiftId, twoHours))
                .isInstanceOf(ScheduleNotFoundException.class);
        recordOvertime.record(minji, shiftId, twoHours);

        JsonNode mine = onlyShift(minji);
        assertThat(mine.at("/team/shift/overtime/minutes").asInt()).isEqualTo(120);
        assertThat(mine.at("/team/shift/overtime/side").asText()).isEqualTo("AFTER");
        assertThat(mine.at("/team/shift/overtime/note").asText()).isEqualTo("마감 정리");
        assertThat(mine.has("shift")).as("개인 근무 자리는 비어 있다").isFalse();
        JsonNode detail = read(minji, "/v1/schedules/" + shiftId);
        assertThat(detail.at("/team/shift/overtime/minutes").asInt()).isEqualTo(120);
        ResponseEntity<String> ownerView = get("/v1/schedules/" + shiftId, as(owner));
        if (ownerView.getStatusCode().is2xxSuccessful()) {
            assertThat(json.readTree(ownerView.getBody())
                            .at("/team/shift/overtime")
                            .isMissingNode())
                    .as("모임장이 근무를 봐도 멤버의 연장은 실리지 않는다")
                    .isTrue();
        }
        assertThat(jdbc.queryForObject(
                        "SELECT o.note_enc FROM shift_overtimes o JOIN schedules s ON s.id = o.schedule_id"
                                + " WHERE o.schedule_id = ? AND s.user_id = ?",
                        byte[].class,
                        shiftId,
                        minji))
                .as("메모는 잠근다")
                .isNotEqualTo("마감 정리".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        // 같은 사람의 근무가 그대로인 다시 게시 — 일정이 같은 id로 이어져 연장도 그대로다.
        paint(owner, rosterId, seoyeon, start.plusDays(1), "open");
        assertThat(publish(owner, rosterId, openWarnings(owner, rosterId)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        JsonNode kept = onlyShift(minji);
        assertThat(kept.get("id").asText()).isEqualTo(shiftId.toString());
        assertThat(kept.at("/team/shift/overtime/minutes").asInt()).isEqualTo(120);

        // 근무가 바뀌면(오픈 → 마감) 근무표는 일정을 지우고 새로 만든다 — 새 근무에 옛 연장이 붙지 않는다.
        paint(owner, rosterId, minji, start, "close");
        assertThat(publish(owner, rosterId, openWarnings(owner, rosterId)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        JsonNode changed = onlyShift(minji);
        assertThat(changed.get("id").asText()).isNotEqualTo(shiftId.toString());
        assertThat(changed.at("/team/shift/overtime").isMissingNode()).isTrue();
    }

    /**
     * 연장 끝점(HTTP)과 근무표가 근무를 바꿀 때(#533 설계 메모 1~3): 배정된 멤버만 남기고, 같은 칸을 다시 게시하면 연장이 남고, 근무 종류가 바뀌면
     * (오픈 → 마감) 연장을 지우고 남긴 사람에게 한 번 알린다. 지난날 근무의 연장은 근무표를 지워도 남는다.
     */
    @Test
    void aChangedShiftDropsItsOvertimeOnceAndAPastShiftKeepsIt() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        UUID seoyeon = person("서연");
        JsonNode team = team(owner, "카페팀");
        joined(minji, team);
        joined(seoyeon, team);
        String rosterId = roster(owner, idOf(team), List.of(minji, seoyeon));
        post("/v1/rosters/" + rosterId + "/start", as(owner), "{}");
        paint(owner, rosterId, minji, start, "open");
        assertThat(publish(owner, rosterId, openWarnings(owner, rosterId)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String shiftId = onlyShift(minji).get("id").asText();
        String overtime = "/v1/schedules/" + shiftId + "/overtime";
        String twoHours = "{\"minutes\": 120, \"side\": \"AFTER\", \"note\": \"마감 정리\"}";

        assertThat(send(owner, HttpMethod.PUT, overtime, twoHours).getStatusCode())
                .as("모임장은 멤버의 근무에 연장을 남기지 못한다")
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(send(seoyeon, HttpMethod.PUT, overtime, twoHours).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<String> recorded = send(minji, HttpMethod.PUT, overtime, twoHours);
        assertThat(recorded.getStatusCode()).as(recorded.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(recorded.getBody()).get("minutes").asInt()).isEqualTo(120);
        assertThat(onlyShift(minji).at("/team/shift/overtime/minutes").asInt()).isEqualTo(120);

        paint(owner, rosterId, seoyeon, start.plusDays(1), "open");
        assertThat(publish(owner, rosterId, openWarnings(owner, rosterId)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(onlyShift(minji).at("/team/shift/overtime/minutes").asInt())
                .as("같은 칸은 같은 일정이라 연장이 남는다")
                .isEqualTo(120);

        pushes.clear();
        paint(owner, rosterId, minji, start, "close");
        assertThat(publish(owner, rosterId, openWarnings(owner, rosterId)).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_overtimes WHERE schedule_id = ?::uuid", Integer.class, shiftId))
                .isZero();
        awaitUntil(Duration.ofSeconds(5), () -> !overtimePushesTo(minji, "shift_overtime_dropped")
                .isEmpty());
        awaitStaysFalse(
                Duration.ofMillis(300),
                () -> overtimePushesTo(minji, "shift_overtime_dropped").size() > 1);
        PushNotification dropped =
                overtimePushesTo(minji, "shift_overtime_dropped").getFirst();
        assertThat(dropped.title()).isEqualTo("카페팀");
        assertThat(dropped.body())
                .isEqualTo(start.getMonthValue() + "월 " + start.getDayOfMonth() + "일 근무가 바뀌어 남긴 연장 2시간을 삭제했어요.");
        assertThat(dropped.data()).containsEntry("scheduleId", shiftId).containsEntry("date", start.toString());
        assertThat(overtimePushesTo(seoyeon, "shift_overtime_dropped")).isEmpty();

        // 지난날 근무 — 근무표를 지워 근무가 지움 표시돼도 그 연장 기록은 남고 알리지 않는다.
        String closeId = onlyShift(minji).get("id").asText();
        assertThat(send(
                                minji,
                                HttpMethod.PUT,
                                "/v1/schedules/" + closeId + "/overtime",
                                "{\"minutes\": 30, \"side\": \"BEFORE\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        jdbc.update(
                "UPDATE schedules SET start_at = start_at - INTERVAL '30 days', end_at = end_at - INTERVAL '30 days'"
                        + " WHERE id = ?::uuid",
                closeId);
        pushes.clear();

        assertThat(delete("/v1/rosters/" + rosterId, as(owner)).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_overtimes WHERE schedule_id = ?::uuid", Integer.class, closeId))
                .isEqualTo(1);
        awaitStaysFalse(Duration.ofMillis(300), () -> !overtimePushesTo(minji, "shift_overtime_dropped")
                .isEmpty());
    }

    /**
     * 근무 종료 알림(Q1·Q3): 근무가 끝나면 배정된 멤버에게 한 번 — 정기 작업이 두 번 돌아도 한 통이다. 연장 예정이 있으면 예정이 끝날 때 예정 문구로
     * 간다. [안 했어요]·[예정대로 기록]은 앱을 열지 않는 끝점이 받는다. 설정을 끈 사람에게는 가지 않는다.
     */
    @Test
    void theShiftEndAskGoesOncePerShiftAndItsButtonsAnswerWithoutTheApp() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        UUID seoyeon = person("서연");
        UUID jiwoo = person("지우");
        JsonNode team = team(owner, "카페팀");
        for (UUID member : List.of(minji, seoyeon, jiwoo)) {
            joined(member, team);
        }
        String rosterId = roster(owner, idOf(team), List.of(minji, seoyeon, jiwoo));
        post("/v1/rosters/" + rosterId + "/start", as(owner), "{}");
        paint(owner, rosterId, minji, start, "open");
        paint(owner, rosterId, seoyeon, start.plusDays(1), "open");
        paint(owner, rosterId, jiwoo, start.plusDays(2), "open");
        assertThat(publish(owner, rosterId, openWarnings(owner, rosterId)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        String minjiShift = onlyShift(minji).get("id").asText();
        String seoyeonShift = onlyShift(seoyeon).get("id").asText();
        String jiwooShift = onlyShift(jiwoo).get("id").asText();
        // 서연은 근무 전에 연장 예정 1시간을 남겼다.
        assertThat(send(
                                seoyeon,
                                HttpMethod.PUT,
                                "/v1/schedules/" + seoyeonShift + "/overtime",
                                "{\"minutes\": 60, \"side\": \"AFTER\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        // 지우는 설정에서 "근무 종료 후 연장 여부 묻기"를 껐다.
        assertThat(send(jiwoo, HttpMethod.PATCH, "/v1/me/notification-settings", "{\"shiftOvertimeAskEnabled\": false}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        // 미리 넣은 근무가 방금 끝났다(민지·지우 1분 전, 서연은 근무 61분 전 + 예정 60분).
        endedAgo(minjiShift, 1);
        endedAgo(jiwooShift, 1);
        endedAgo(seoyeonShift, 61);
        jdbc.update(
                "UPDATE shift_overtimes SET updated_at = NOW() - INTERVAL '3 hours' WHERE schedule_id = ?::uuid",
                seoyeonShift);
        pushes.clear();

        askOvertimes.askDue(100);
        askOvertimes.askDue(100);

        assertThat(overtimePushesTo(minji, "shift_overtime_ask"))
                .singleElement()
                .satisfies(ask -> {
                    assertThat(ask.title()).isEqualTo("Omnime");
                    assertThat(ask.body()).isEqualTo("오늘 ‘오픈’ 근무가 종료됐어요. 연장 근무를 했나요?");
                    assertThat(ask.actions()).isEqualTo("SHIFT_OVERTIME_ASK");
                    assertThat(ask.data())
                            .containsEntry("scheduleId", minjiShift)
                            .containsEntry("userId", minji.toString())
                            .doesNotContainKey("plannedMinutes");
                });
        assertThat(overtimePushesTo(seoyeon, "shift_overtime_ask"))
                .singleElement()
                .satisfies(ask -> {
                    assertThat(ask.body()).isEqualTo("오늘 ‘오픈’ 근무가 종료됐어요. 연장 예정 1시간대로 근무했나요?");
                    assertThat(ask.actions()).isEqualTo("SHIFT_OVERTIME_PLANNED");
                    assertThat(ask.data()).containsEntry("plannedMinutes", "60").containsEntry("plannedSide", "AFTER");
                });
        assertThat(overtimePushesTo(jiwoo, "shift_overtime_ask"))
                .as("끈 사람에게는 가지 않는다")
                .isEmpty();
        assertThat(overtimePushesTo(owner, "shift_overtime_ask"))
                .as("모임장에게는 가지 않는다")
                .isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM push_deliveries WHERE user_id = ? AND notification_key = ?",
                        Integer.class,
                        minji,
                        "shift_overtime_ask:" + minjiShift))
                .isEqualTo(1);

        ResponseEntity<String> none =
                post("/v1/schedules/" + minjiShift + "/overtime/answer", as(minji), "{\"answer\": \"NONE\"}");
        assertThat(none.getStatusCode()).as(none.getBody()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<String> changed = post(
                "/v1/schedules/" + seoyeonShift + "/overtime/answer",
                as(seoyeon),
                "{\"answer\": \"AS_PLANNED\", \"plannedMinutes\": 90}");
        assertThat(code(changed)).isEqualTo("SHIFT_OVERTIME_PLAN_CHANGED");
        ResponseEntity<String> asPlanned = post(
                "/v1/schedules/" + seoyeonShift + "/overtime/answer",
                as(seoyeon),
                "{\"answer\": \"AS_PLANNED\", \"plannedMinutes\": 60}");
        assertThat(asPlanned.getStatusCode()).as(asPlanned.getBody()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(jdbc.queryForObject(
                        "SELECT a.answer FROM shift_overtime_asks a JOIN schedules s ON s.id = a.schedule_id"
                                + " WHERE a.schedule_id = ?::uuid AND s.user_id = ?",
                        String.class,
                        minjiShift,
                        minji))
                .isEqualTo("NONE");
        assertThat(post("/v1/schedules/" + minjiShift + "/overtime/answer", as(owner), "{\"answer\": \"NONE\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // 답한 뒤 다른 회차가 돌아도 다시 묻지 않는다.
        pushes.clear();
        askOvertimes.askDue(100);
        assertThat(overtimePushesTo(minji, "shift_overtime_ask")).isEmpty();
        assertThat(overtimePushesTo(seoyeon, "shift_overtime_ask")).isEmpty();
    }

    /** 미리 넣은 근무가 {@code minutesAgo}분 전에 끝난 것으로 옮긴다 — 마지막으로 고친 때는 근무 시작 전이다. */
    private void endedAgo(String scheduleId, int minutesAgo) {
        jdbc.update(
                "UPDATE schedules SET end_at = NOW() - make_interval(mins => ?),"
                        + " start_at = NOW() - make_interval(mins => ?) - INTERVAL '8 hours',"
                        + " updated_at = NOW() - make_interval(mins => ?) - INTERVAL '9 hours'"
                        + " WHERE id = ?::uuid",
                minutesAgo,
                minutesAgo,
                minutesAgo,
                scheduleId);
    }

    /** 그 사람에게 간 근무 연장 알림(type으로 가른다). */
    private List<PushNotification> overtimePushesTo(UUID userId, String type) {
        return pushes.deliveriesTo(userId).stream()
                .map(RecordingPushGateway.Delivery::notification)
                .filter(notification -> type.equals(notification.data().get("type")))
                .toList();
    }

    @Test
    void leavingTheTeamTakesTheMemberOffItsRostersAndTheirShiftsAway() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        UUID seoyeon = person("서연");
        JsonNode team = team(owner, "카페팀");
        joined(minji, team);
        joined(seoyeon, team);
        String published = roster(owner, idOf(team), List.of(minji, seoyeon));
        post("/v1/rosters/" + published + "/start", as(owner), "{}");
        paint(owner, published, minji, start, "open");
        assertThat(publish(owner, published, openWarnings(owner, published)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        paint(owner, published, minji, start.plusDays(1), "open");
        String draft = roster(owner, idOf(team), List.of(minji, seoyeon));
        String shiftId = onlyShift(minji).get("id").asText();

        ResponseEntity<String> left = post("/v1/teams/" + idOf(team) + "/leave", as(minji), "{}");
        assertThat(left.getStatusCode().is2xxSuccessful()).as(left.getBody()).isTrue();

        assertThat(shiftsOf(minji)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT deleted_via FROM schedules WHERE id = ?::uuid", String.class, shiftId))
                .as("앞으로 근무는 근무표가 지운다 — 근무표에서 빼는 것과 같은 길")
                .isEqualTo("ROSTER");
        for (String rosterId : List.of(published, draft)) {
            JsonNode roster = read(owner, "/v1/rosters/" + rosterId);
            JsonNode row = leftRow(roster, minji);
            assertThat(row.get("left").asBoolean()).as("줄은 \"탈퇴한 멤버\"로 남는다").isTrue();
            assertThat(row.get("name").isNull()).as("이름 없이").isTrue();
            assertThat(roster.get("assignments").toString()).as("앞으로 칸은 비었다").doesNotContain(minji.toString());
        }
        JsonNode table = read(owner, "/v1/rosters/" + published + "/published");
        assertThat(leftRow(table, minji).get("left").asBoolean()).isTrue();
        assertThat(table.get("assignments").toString()).doesNotContain(minji.toString());
        assertThat(status(minji, "/v1/rosters/" + published + "/published")).isEqualTo(HttpStatus.NOT_FOUND);
        awaitUntil(Duration.ofSeconds(5), () -> !rosterPushesTo(owner).isEmpty());
        assertThat(rosterPushesTo(owner))
                .singleElement()
                .isEqualTo("카페팀 12월 근무표: " + nicknameOf(minji) + "님이 모임을 나가 빈 근무 2개가 생겼어요.");
    }

    private static JsonNode leftRow(JsonNode roster, UUID userId) {
        for (JsonNode row : roster.get("members")) {
            if (row.get("userId").asText().equals(userId.toString())) {
                return row;
            }
        }
        throw new AssertionError("no row for " + userId);
    }

    @Test
    void kickingAMemberTakesThemOffItsRostersAndTheirShiftsAway() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        UUID seoyeon = person("서연");
        JsonNode team = team(owner, "카페팀");
        joined(minji, team);
        joined(seoyeon, team);
        String rosterId = roster(owner, idOf(team), List.of(minji, seoyeon));
        post("/v1/rosters/" + rosterId + "/start", as(owner), "{}");
        paint(owner, rosterId, seoyeon, start, "open");
        assertThat(publish(owner, rosterId, openWarnings(owner, rosterId)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(shiftsOf(seoyeon)).hasSize(1);

        assertThat(delete("/v1/teams/" + idOf(team) + "/members/" + seoyeon, as(owner))
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();

        assertThat(shiftsOf(seoyeon)).isEmpty();
        JsonNode draft = read(owner, "/v1/rosters/" + rosterId);
        assertThat(leftRow(draft, seoyeon).get("left").asBoolean()).isTrue();
        assertThat(leftRow(draft, minji).get("left").asBoolean()).isFalse();
        assertThat(read(owner, "/v1/rosters/" + rosterId + "/published").get("assignments"))
                .as("게시된 표에서도 떠난 사람의 앞으로 칸은 보이지 않는다")
                .isEmpty();
        assertThat(read(owner, "/v1/rosters/" + rosterId + "/warnings")
                        .get("shortages")
                        .toString())
                .as("비워진 칸은 부족으로 보인다")
                .contains(start.toString());
    }

    @Test
    void publishingAShiftAfterTheTeamEndsIsRefusedAndWritesNothing() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        UUID seoyeon = person("서연");
        JsonNode team = team(owner, "카페팀");
        joined(minji, team);
        joined(seoyeon, team);
        String rosterId = roster(owner, idOf(team), List.of(minji, seoyeon));
        post("/v1/rosters/" + rosterId + "/start", as(owner), "{}");
        paint(owner, rosterId, minji, start.plusDays(5), "open");
        jdbc.update(
                "UPDATE teams SET ends_at = ?, end_policy = 'ARCHIVE' WHERE id = ?::uuid",
                start.plusDays(2).atStartOfDay(SEOUL).toOffsetDateTime(),
                idOf(team));

        ResponseEntity<String> refused = publish(owner, rosterId, openWarnings(owner, rosterId));

        assertThat(refused.getStatusCode()).as(refused.getBody()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(refused)).isEqualTo("TEAM_SCHEDULE_AFTER_END");
        assertThat(shiftsOf(minji)).isEmpty();
        assertThat(read(owner, "/v1/rosters/" + rosterId)
                        .get("publishedRevision")
                        .asInt())
                .as("한 트랜잭션이라 게시도 남지 않는다")
                .isZero();
    }

    /** 근무표 알림은 일의 알림이라 차단 관계를 보지 않는다(2026-10-30 "공과 사는 구분"). */
    @Test
    void rosterNoticesReachAMemberEvenAcrossABlock() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        UUID seoyeon = person("서연");
        JsonNode team = team(owner, "카페팀");
        joined(minji, team);
        joined(seoyeon, team);
        String rosterId = roster(owner, idOf(team), List.of(minji, seoyeon));
        post("/v1/rosters/" + rosterId + "/start", as(owner), "{}");
        paint(owner, rosterId, minji, start, "open");
        block(minji, owner);
        pushes.clear();

        assertThat(publish(owner, rosterId, openWarnings(owner, rosterId)).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        awaitUntil(Duration.ofSeconds(5), () -> !rosterPushesTo(minji).isEmpty());
        assertThat(rosterPushesTo(minji)).singleElement().asString().contains("올라왔어요");
        assertThat(shiftsOf(minji)).hasSize(1);
    }

    @Test
    void startingIsRefusedWhileThePrecheckFindsAShortage() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        JsonNode team = team(owner, "카페팀");
        joined(minji, team);
        String rosterId = roster(owner, idOf(team), List.of(minji));

        ResponseEntity<String> refused = post("/v1/rosters/" + rosterId + "/start", as(owner), "{}");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(refused)).isEqualTo("ROSTER_PRECHECK_FAILED");
        assertThat(json.readTree(refused.getBody()).at("/details/0/shortage").asBoolean())
                .isTrue();
    }

    // ---- 돕는 것

    private String roster(UUID owner, String team, List<UUID> members) throws Exception {
        ResponseEntity<String> template = post(
                "/v1/teams/" + team + "/roster-templates",
                as(owner),
                """
                {"name": "카페 기본", "rules": {
                  "positions": [{"id": "barista", "name": "바리스타", "shortName": "바"}],
                  "shifts": [
                    {"id": "open", "name": "오픈", "code": "D", "start": "07:00", "end": "15:00", "breakMinutes": 60},
                    {"id": "close", "name": "마감", "code": "E", "start": "15:00", "end": "23:00", "breakMinutes": 60}],
                  "demand": [
                    {"shiftId": "open", "positionId": "barista", "weekday": 1, "weekend": 1},
                    {"shiftId": "close", "positionId": "barista", "weekday": 0, "weekend": 0}]}}
                """);
        assertThat(template.getStatusCode()).as(template.getBody()).isEqualTo(HttpStatus.CREATED);
        List<String> rows = new ArrayList<>();
        members.forEach(member -> rows.add("{\"userId\": \"" + member + "\", \"positionIds\": [\"barista\"]}"));
        ResponseEntity<String> created = post(
                "/v1/teams/" + team + "/rosters",
                as(owner),
                """
                {"title": "12월 근무표", "startDate": "%s", "endDate": "%s", "mode": "DIRECT", "templateId": "%s",
                 "members": [%s]}
                """
                        .formatted(
                                start,
                                start.plusDays(13),
                                json.readTree(template.getBody()).get("id").asText(),
                                String.join(",", rows)));
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(created.getBody()).get("id").asText();
    }

    private void paint(UUID owner, String rosterId, UUID member, LocalDate date, String shift) {
        ResponseEntity<String> painted = send(
                owner,
                HttpMethod.PUT,
                "/v1/rosters/" + rosterId + "/assignments",
                """
                {"days": [{"userId": "%s", "date": "%s", "shifts": [{"shiftId": "%s", "positionId": "barista"}]}]}
                """
                        .formatted(member, date, shift));
        assertThat(painted.getStatusCode()).as(painted.getBody()).isEqualTo(HttpStatus.OK);
    }

    private ResponseEntity<String> publish(UUID owner, String rosterId, Integer confirmed) {
        return post(
                "/v1/rosters/" + rosterId + "/publish",
                as(owner),
                "{\"timezone\": \"Asia/Seoul\", \"confirmedOpenWarnings\": " + confirmed + "}");
    }

    private int openWarnings(UUID owner, String rosterId) throws Exception {
        return read(owner, "/v1/rosters/" + rosterId + "/warnings")
                .get("openWarnings")
                .asInt();
    }

    /** 그 사람에게 간 근무표 알림의 본문. */
    private List<String> rosterPushesTo(UUID userId) {
        return pushes.deliveriesTo(userId).stream()
                .filter(delivery ->
                        delivery.notification().data().getOrDefault("type", "").startsWith("roster_"))
                .map(delivery -> delivery.notification().body())
                .toList();
    }

    /** 그 사람 캘린더(기간 조회)의 근무들. */
    private List<JsonNode> shiftsOf(UUID viewer) throws Exception {
        OffsetDateTime from = start.atStartOfDay(SEOUL).toOffsetDateTime();
        JsonNode listed = read(
                viewer,
                "/v1/schedules/range?from=" + from.toInstant() + "&to="
                        + from.plusDays(14).toInstant());
        List<JsonNode> shifts = new ArrayList<>();
        listed.forEach(row -> {
            if (!row.at("/team/shift").isMissingNode() && !row.at("/team/shift").isNull()) {
                shifts.add(row);
            }
        });
        return shifts;
    }

    private JsonNode onlyShift(UUID viewer) throws Exception {
        List<JsonNode> shifts = shiftsOf(viewer);
        assertThat(shifts).hasSize(1);
        return shifts.getFirst();
    }
}
