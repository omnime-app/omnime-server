package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 근무표 권한 시험들이 함께 쓰는 사람과 근무표 — 실제 HTTP로 모임·근무 규칙·근무표를 만들고 칠하고 게시한다. 근무표는 오늘부터 7일 뒤에 시작하는 2주이고
 * 근무 규칙은 오픈·마감 두 근무, 바리스타 하나다.
 */
abstract class RosterE2ESupport extends BlockBoundaryE2ESupport {

    protected final LocalDate start = LocalDate.now(SEOUL).plusDays(7);

    // ---- 사람과 근무표 ----

    /** A 모임장 · B·E·G 근무 · C 근무 안 함 · D 바깥 · F 앞 모임장. */
    protected record Cast(UUID a, UUID b, UUID c, UUID d, UUID e, UUID f, UUID g, JsonNode team) {

        String teamId() {
            return idOf(team);
        }
    }

    protected Cast cast() throws Exception {
        UUID f = person("앞모임장");
        JsonNode team = team(f, "카페팀");
        UUID a = person("모임장");
        UUID b = person("민지");
        UUID c = person("서연");
        UUID e = person("하은");
        UUID g = person("준호");
        for (UUID member : List.of(a, b, c, e, g)) {
            joined(member, team);
        }
        ResponseEntity<String> handed =
                send(f, HttpMethod.PUT, "/v1/teams/" + idOf(team) + "/owner", "{\"userId\": \"" + a + "\"}");
        assertThat(handed.getStatusCode()).as(handed.getBody()).isEqualTo(HttpStatus.NO_CONTENT);
        UUID d = person("바깥");
        return new Cast(a, b, c, d, e, f, g, team);
    }

    /** A·B·E·G가 근무하는 게시된 직접 배정 근무표 — B 첫날, E 둘째 날, G 셋째 날, A 넷째 날 오픈. */
    protected String published(Cast cast) throws Exception {
        String roster = rosterIn(
                cast.a(),
                cast.teamId(),
                List.of(cast.a(), cast.b(), cast.e(), cast.g()),
                Map.of(),
                "\"mode\": \"DIRECT\"");
        paint(cast.a(), roster, cast.b(), start);
        paint(cast.a(), roster, cast.e(), start.plusDays(1));
        paint(cast.a(), roster, cast.g(), start.plusDays(2));
        paint(cast.a(), roster, cast.a(), start.plusDays(3));
        publish(cast.a(), roster);
        return roster;
    }

    protected String requestsRoster(Cast cast) throws Exception {
        return requestsRosterIn(cast.a(), cast.teamId(), List.of(cast.a(), cast.b(), cast.g()));
    }

    protected String requestsRosterIn(UUID owner, String team, List<UUID> members) throws Exception {
        return rosterIn(
                owner,
                team,
                members,
                Map.of(),
                "\"mode\": \"REQUESTS\", \"requestDeadline\": \"%s\", \"timezone\": \"Asia/Seoul\""
                        .formatted(Instant.now().plus(Duration.ofDays(3))));
    }

    /** 사람마다 주 최대 근무 일수를 정해 둔 게시된 근무표 — 사람마다 첫날부터 하루씩 오픈. */
    protected String rosterWithLimits(UUID owner, String team, Map<UUID, Integer> limits, List<UUID> members)
            throws Exception {
        String roster = rosterIn(owner, team, members, limits, "\"mode\": \"DIRECT\"");
        for (int i = 0; i < members.size(); i++) {
            paint(owner, roster, members.get(i), start.plusDays(i));
        }
        publish(owner, roster);
        return roster;
    }

    protected String template(UUID owner, String team) throws Exception {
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
        return json.readTree(template.getBody()).get("id").asText();
    }

    protected String rosterIn(UUID owner, String team, List<UUID> members, Map<UUID, Integer> limits, String mode)
            throws Exception {
        List<String> rows = new ArrayList<>();
        members.forEach(member -> rows.add("{\"userId\": \"" + member + "\", \"positionIds\": [\"barista\"]"
                + (limits.containsKey(member) ? ", \"weeklyMaxDays\": " + limits.get(member) : "") + "}"));
        ResponseEntity<String> created = post(
                "/v1/teams/" + team + "/rosters",
                as(owner),
                """
                {"title": "12월 근무표", "startDate": "%s", "endDate": "%s", "templateId": "%s", "members": [%s], %s}
                """
                        .formatted(start, start.plusDays(13), template(owner, team), String.join(",", rows), mode));
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        String roster = json.readTree(created.getBody()).get("id").asText();
        if (mode.contains("DIRECT")) {
            ResponseEntity<String> editing = post("/v1/rosters/" + roster + "/start", as(owner), "{}");
            assertThat(editing.getStatusCode()).as(editing.getBody()).isEqualTo(HttpStatus.OK);
        }
        return roster;
    }

    protected void paint(UUID owner, String rosterId, UUID member, LocalDate date) {
        ResponseEntity<String> painted = send(
                owner,
                HttpMethod.PUT,
                "/v1/rosters/" + rosterId + "/assignments",
                """
                {"days": [{"userId": "%s", "date": "%s", "shifts": [{"shiftId": "open", "positionId": "barista"}]}]}
                """
                        .formatted(member, date));
        assertThat(painted.getStatusCode()).as(painted.getBody()).isEqualTo(HttpStatus.OK);
    }

    protected void publish(UUID owner, String rosterId) throws Exception {
        int open = read(owner, "/v1/rosters/" + rosterId + "/warnings")
                .get("openWarnings")
                .asInt();
        ResponseEntity<String> published = post(
                "/v1/rosters/" + rosterId + "/publish",
                as(owner),
                "{\"timezone\": \"Asia/Seoul\", \"confirmedOpenWarnings\": " + open + "}");
        assertThat(published.getStatusCode()).as(published.getBody()).isEqualTo(HttpStatus.OK);
    }

    /** {@code from}의 그날 오픈을 {@code to}에게 넘기는 요청. */
    protected String give(UUID from, String rosterId, LocalDate date, UUID to) throws Exception {
        ResponseEntity<String> asked = post(
                "/v1/rosters/" + rosterId + "/swaps",
                as(from),
                """
                {"kind": "GIVE", "from": {"date": "%s", "shiftId": "open"}, "targetUserId": "%s", "message": "병원 예약이 있어요"}
                """
                        .formatted(date, to));
        assertThat(asked.getStatusCode()).as(asked.getBody()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(asked.getBody()).get("id").asText();
    }

    /** 모임장이 그 멤버에게 그날 오픈을 물어본다. */
    protected String ask(UUID owner, String rosterId, UUID member, LocalDate date) throws Exception {
        ResponseEntity<String> asked = post(
                "/v1/rosters/" + rosterId + "/asks",
                as(owner),
                """
                {"userId": "%s", "date": "%s", "shiftId": "open", "positionId": "barista"}
                """
                        .formatted(member, date));
        assertThat(asked.getStatusCode()).as(asked.getBody()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(asked.getBody()).get("askId").asText();
    }

    protected static List<String> inviteesOf(JsonNode swap) {
        List<String> found = new ArrayList<>();
        swap.get("invitees").forEach(invitee -> found.add(invitee.get("userId").asText()));
        return found;
    }

    protected static JsonNode row(JsonNode roster, UUID userId) {
        for (JsonNode member : roster.get("members")) {
            if (member.get("userId").asText().equals(userId.toString())) {
                return member;
            }
        }
        throw new AssertionError("no member row for " + userId);
    }
}
