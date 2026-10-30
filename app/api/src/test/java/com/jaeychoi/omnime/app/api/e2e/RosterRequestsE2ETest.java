package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.roster.request.AdvanceRosterRequests;
import com.jaeychoi.omnime.domain.roster.solve.RunRosterSolve;

/**
 * 신청 받기가 실제 저장소·알림·정기 작업을 지나 닿는 모습 — 열기(근무할 멤버에게 알림) → 보내기(근무하지 않는 멤버는 404) → 다시 알리기 →
 * 마감 하루 전(보내지 않은 사람에게 한 번) → 마감(계산이 저절로 실리고, 진짜 풀이기가 대안을 찾아 모임장에게 한 번) → 대안 고르기 → 물어보기·수락(칸이 들어가고 모임장에게 이름과 함께) →
 * 게시 뒤 내 근무 요약의 못 들어준 신청.
 */
class RosterRequestsE2ETest extends BlockBoundaryE2ESupport {

    private final LocalDate start = LocalDate.now(SEOUL).plusDays(7);

    @Autowired
    private AdvanceRosterRequests advance;

    @Autowired
    private RunRosterSolve runRosterSolve;

    @Test
    void requestsOpenGetSentCloseAtTheDeadlineAndFeedAnAcceptedAsk() throws Exception {
        UUID owner = person("모임장");
        UUID minji = person("민지");
        UUID seoyeon = person("서연");
        UUID outsider = person("근무 안 함");
        JsonNode team = team(owner, "카페팀");
        for (UUID member : List.of(minji, seoyeon, outsider)) {
            joined(member, team);
        }
        String rosterId = requestsRoster(owner, idOf(team), List.of(minji, seoyeon));
        String base = "/v1/rosters/" + rosterId;

        ResponseEntity<String> opened = post(base + "/open-requests", as(owner), "{}");
        assertThat(opened.getStatusCode()).as(opened.getBody()).isEqualTo(HttpStatus.OK);
        awaitUntil(Duration.ofSeconds(5), () -> !requestPushesTo(seoyeon).isEmpty());
        assertThat(requestPushesTo(minji)).singleElement().asString().startsWith("카페팀 12월 근무표 신청을 받고 있어요.");
        assertThat(requestPushesTo(owner)).isEmpty();
        assertThat(requestPushesTo(outsider)).isEmpty();
        assertThat(status(outsider, base + "/requests/me")).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<String> sent = send(
                minji,
                HttpMethod.PUT,
                base + "/requests/me",
                """
                {"days": [{"date": "%s", "kind": "OFF_WISH"}, {"date": "%s", "kind": "UNAVAILABLE"}], "note": "고마워요"}
                """
                        .formatted(start, start.plusDays(2)));
        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_requests WHERE roster_id = ?::uuid AND note_enc IS NOT NULL",
                        Integer.class,
                        rosterId))
                .isEqualTo(1);
        assertThat(read(owner, base + "/requests").get("submittedCount").asInt())
                .isEqualTo(1);

        pushes.clear();
        assertThat(read(owner, base + "/requests").get("memberCount").asInt()).isEqualTo(2);
        ResponseEntity<String> reminded = post(base + "/requests/remind", as(owner), "{}");
        assertThat(json.readTree(reminded.getBody()).get("remindedCount").asInt())
                .isEqualTo(1);
        awaitUntil(Duration.ofSeconds(5), () -> !requestPushesTo(seoyeon).isEmpty());
        assertThat(requestPushesTo(seoyeon)).singleElement().asString().contains("신청을 기다리고 있어요");

        pushes.clear();
        jdbc.update(
                "UPDATE rosters SET request_deadline = ? WHERE id = ?::uuid",
                java.sql.Timestamp.from(Instant.now().plus(Duration.ofHours(2))),
                rosterId);
        advance.notifyDue(100);
        advance.notifyDue(100);
        awaitUntil(Duration.ofSeconds(5), () -> !requestPushesTo(seoyeon).isEmpty());
        assertThat(requestPushesTo(seoyeon)).containsExactly("카페팀 12월 근무표 신청이 내일 마감돼요.");
        assertThat(requestPushesTo(minji)).isEmpty();

        pushes.clear();
        jdbc.update(
                "UPDATE rosters SET request_deadline = ? WHERE id = ?::uuid",
                java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
                rosterId);
        advance.closeDue(100);
        advance.closeDue(100);
        assertThat(read(owner, base).get("status").asText()).as("닫으면 바로 대안 고르기").isEqualTo("CHOOSING");
        assertThat(code(send(minji, HttpMethod.PUT, base + "/requests/me", "{\"days\": []}")))
                .isEqualTo("ROSTER_REQUESTS_CLOSED");

        // 마감이 계산을 저절로 실었다(Q4) — 워커 대신 바로 돌린다. 진짜 풀이기(CP-SAT)가 푼다.
        JsonNode queued = read(owner, base + "/solve-runs/latest");
        assertThat(queued.get("status").asText()).isEqualTo("QUEUED");
        assertThat(code(post(base + "/solve-runs", as(owner), "{\"kind\": \"FILL\"}")))
                .as("고르기 전에는 다듬을 표가 없다")
                .isEqualTo("ROSTER_NOT_SOLVABLE");
        runRosterSolve.run(UUID.fromString(queued.get("runId").asText()));
        JsonNode solved = read(owner, base + "/solve-runs/latest");
        assertThat(solved.get("outcome").asText()).as(solved.toString()).isEqualTo("FOUND");
        assertThat(solved.get("candidates")).isNotEmpty();
        assertThat(solved.get("candidates"))
                .allSatisfy(candidate ->
                        assertThat(candidate.get("violations").asInt()).isZero());
        assertThat(read(owner, base).get("status").asText()).isEqualTo("CHOOSING");
        awaitUntil(
                Duration.ofSeconds(5), () -> !pushesOfType(owner, "roster_run").isEmpty());
        assertThat(pushesOfType(owner, "roster_run"))
                .singleElement()
                .asString()
                .startsWith("카페팀 12월 근무표 ")
                .endsWith("개가 준비됐어요.");
        JsonNode preview = read(
                owner,
                base + "/candidates/" + solved.at("/candidates/0/candidateId").asText());
        assertThat(preview.get("assignments")).hasSize(14);
        assertThat(preview.get("assignments"))
                .as("\"안 돼요\"인 날에는 배정하지 않는다")
                .noneMatch(cell -> cell.get("userId").asText().equals(minji.toString())
                        && cell.get("date").asText().equals(start.plusDays(2).toString()));
        ResponseEntity<String> chosen = post(
                base + "/candidates/" + solved.at("/candidates/0/candidateId").asText() + "/choose", as(owner), "{}");
        assertThat(chosen.getStatusCode()).as(chosen.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(chosen.getBody()).get("status").asText()).isEqualTo("EDITING");

        pushes.clear();
        ResponseEntity<String> asked = post(
                base + "/asks",
                as(owner),
                """
                {"userId": "%s", "date": "%s", "shiftId": "open", "positionId": "barista"}
                """
                        .formatted(minji, start.plusDays(2)));
        assertThat(asked.getStatusCode()).as(asked.getBody()).isEqualTo(HttpStatus.CREATED);
        String askId = json.readTree(asked.getBody()).get("askId").asText();
        awaitUntil(Duration.ofSeconds(5), () -> !askPushesTo(minji).isEmpty());
        assertThat(askPushesTo(minji)).singleElement().asString().endsWith("오픈 바리스타를 맡아 줄 수 있나요?");
        assertThat(status(seoyeon, "/v1/roster-asks/" + askId)).isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<String> accepted = post("/v1/roster-asks/" + askId + "/accept", as(minji), "{}");
        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        awaitUntil(Duration.ofSeconds(5), () -> !pushesOfType(owner, "roster_ask_answered")
                .isEmpty());
        assertThat(pushesOfType(owner, "roster_ask_answered"))
                .as("모임장은 물어본 사람의 시트를 열 수 없다 — 답 알림은 갈래가 따로다")
                .singleElement()
                .asString()
                .endsWith("오픈을 맡기로 했어요.");
        assertThat(askPushesTo(owner)).isEmpty();
        assertThat(status(owner, "/v1/roster-asks/" + askId)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(code(post("/v1/roster-asks/" + askId + "/decline", as(minji), "{}")))
                .isEqualTo("ROSTER_ASK_CLOSED");

        paint(owner, rosterId, minji, start);
        for (int day = 1; day < 14; day++) {
            if (day != 2) {
                paint(owner, rosterId, seoyeon, start.plusDays(day));
            }
        }
        int open = read(owner, base + "/warnings").get("openWarnings").asInt();
        ResponseEntity<String> published = post(
                base + "/publish",
                as(owner),
                "{\"timezone\": \"Asia/Seoul\", \"confirmedOpenWarnings\": " + open + "}");
        assertThat(published.getStatusCode()).as(published.getBody()).isEqualTo(HttpStatus.OK);

        JsonNode mine = read(minji, base + "/me");
        assertThat(mine.get("requestsTotal").asInt()).isEqualTo(1);
        assertThat(mine.get("requestsMet").asInt()).isZero();
        assertThat(mine.at("/unmet/0/kind").asText()).isEqualTo("OFF_WISH");
        assertThat(mine.at("/unmet/0/reason").asText()).isEqualTo("그날 오픈 바리스타 근무에 1명이 필요했어요.");
        assertThat(status(outsider, base + "/me")).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private String requestsRoster(UUID owner, String team, List<UUID> members) throws Exception {
        ResponseEntity<String> template = post(
                "/v1/teams/" + team + "/roster-templates",
                as(owner),
                """
                {"name": "오픈만", "rules": {
                  "positions": [{"id": "barista", "name": "바리스타", "shortName": "바"}],
                  "shifts": [{"id": "open", "name": "오픈", "code": "D", "start": "07:00", "end": "15:00", "breakMinutes": 60}],
                  "demand": [{"shiftId": "open", "positionId": "barista", "weekday": 1, "weekend": 1}]}}
                """);
        assertThat(template.getStatusCode()).as(template.getBody()).isEqualTo(HttpStatus.CREATED);
        StringBuilder rows = new StringBuilder();
        for (UUID member : members) {
            rows.append(rows.isEmpty() ? "" : ",")
                    .append("{\"userId\": \"")
                    .append(member)
                    .append("\", \"positionIds\": [\"barista\"]}");
        }
        ResponseEntity<String> created = post(
                "/v1/teams/" + team + "/rosters",
                as(owner),
                """
                {"title": "12월 근무표", "startDate": "%s", "endDate": "%s", "mode": "REQUESTS", "templateId": "%s",
                 "members": [%s], "requestDeadline": "%s", "timezone": "Asia/Seoul"}
                """
                        .formatted(
                                start,
                                start.plusDays(13),
                                json.readTree(template.getBody()).get("id").asText(),
                                rows,
                                Instant.now().plus(Duration.ofDays(3))));
        assertThat(created.getStatusCode()).as(created.getBody()).isEqualTo(HttpStatus.CREATED);
        return json.readTree(created.getBody()).get("id").asText();
    }

    private void paint(UUID owner, String rosterId, UUID member, LocalDate date) {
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

    private List<String> requestPushesTo(UUID userId) {
        return pushesOfType(userId, "roster_requests");
    }

    private List<String> askPushesTo(UUID userId) {
        return pushesOfType(userId, "roster_ask");
    }

    private List<String> pushesOfType(UUID userId, String type) {
        return pushes.deliveriesTo(userId).stream()
                .filter(delivery -> type.equals(delivery.notification().data().get("type")))
                .map(delivery -> delivery.notification().body())
                .toList();
    }
}
