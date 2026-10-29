package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 근무표 게시가 실제 저장소·일정·알림을 지나 닿는 모습(근무표 서버 설계 4·6절). 칸 하나 = 그 멤버의 모임 일정 하나이고 일정 응답의
 * {@code team.shift}가 근무를 말한다. 근무는 모임 일정 목록에 들지 않고 앱에서 고치거나 지울 수 없다. 다시 게시하면 차이만 반영되고, 근무표를
 * 지우면 근무도 지워진다. 모임을 떠나면 그 사람의 근무는 지워진다.
 */
class RosterPublishE2ETest extends BlockBoundaryE2ESupport {

    private final LocalDate start = LocalDate.now(SEOUL).plusDays(7);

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
        assertThat(OffsetDateTime.parse(minjiShift.get("startAt").asText()))
                .isEqualTo(start.atTime(7, 0).atZone(SEOUL).toOffsetDateTime());
        String minjiShiftId = minjiShift.get("id").asText();
        assertThat(shiftsOf(owner)).as("모임장의 캘린더에 모두의 근무가 쌓이지 않는다").isEmpty();
        assertThat(shiftsOf(outsider)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_assignments WHERE roster_id = ?::uuid AND revision = 1"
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
            assertThat(roster.get("members").toString()).doesNotContain(minji.toString());
            assertThat(roster.get("assignments").toString()).doesNotContain(minji.toString());
        }
        assertThat(read(owner, "/v1/rosters/" + published + "/published")
                        .get("members")
                        .toString())
                .doesNotContain(minji.toString());
        assertThat(status(minji, "/v1/rosters/" + published + "/published")).isEqualTo(HttpStatus.NOT_FOUND);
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
        assertThat(read(owner, "/v1/rosters/" + rosterId).get("members"))
                .extracting(member -> member.get("userId").asText())
                .containsExactly(minji.toString());
        assertThat(read(owner, "/v1/rosters/" + rosterId + "/published").get("assignments"))
                .as("게시된 표에서도 떠난 사람의 칸은 보이지 않는다")
                .isEmpty();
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
