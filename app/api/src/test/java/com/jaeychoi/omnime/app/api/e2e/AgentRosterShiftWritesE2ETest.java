package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.ai.AgentPlannedEvent;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 근무표가 만든 근무는 근무표의 길로만 바뀐다(2026-10-31 사용자) — 멤버는 근무 바꾸기, 모임장은 근무표 칸 바꾸기 카드. 일정 쪽 길(Omni의 지우기·바꾸기,
 * 앱의 일정 수정·지우기, 남아 있던 카드의 수락)은 누구에게도 근무를 바꾸지 못하고, 자동 모드여도 아무것도 바로 하지 않는다. 모델만 대역이다.
 */
@Import(AgentE2EConfig.class)
class AgentRosterShiftWritesE2ETest extends RosterE2ESupport {
    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");

    @Autowired
    private ReplayingAgentModel model;

    @Autowired
    private RunInterpretationJob runInterpretationJob;

    @Autowired
    private ScheduleInterpretationService scheduleInterpretationService;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    /** 멤버(B)의 근무 — 지우기·바꾸기 모두 카드 없이 ROSTER_SHIFT, 다음 길은 근무 바꾸기. 자동 모드·확신 99여도 바뀌지 않는다. */
    @Test
    void aMembersOwnShiftGetsNoCardFromTheScheduleToolsAndPointsToASwap() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        UUID shift = shiftOf(roster, cast.b());

        List<String> results = tryToCancelAndMove(cast.b(), "근무 빼 줘");

        for (String result : results) {
            assertThat(result)
                    .as(result)
                    .contains("\"not_proposed\":\"ROSTER_SHIFT\"")
                    .contains("근무 바꾸기")
                    .doesNotContain("waiting_for");
        }
        assertNothingChanged(cast.b(), shift);
    }

    /** 모임장(A)의 자기 근무 — 같은 막힘, 다음 길은 근무표 칸 바꾸기 카드(모임장은 근무 바꾸기를 보내지 못한다). */
    @Test
    void theLeadersOwnShiftIsRefusedTooAndPointsToTheCellCard() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        UUID shift = shiftOf(roster, cast.a());

        List<String> results = tryToCancelAndMove(cast.a(), "내 근무 빼 줘");

        for (String result : results) {
            assertThat(result)
                    .as(result)
                    .contains("\"not_proposed\":\"ROSTER_SHIFT\"")
                    .contains("근무표 칸 바꾸기")
                    .doesNotContain("근무 바꾸기)");
        }
        assertNothingChanged(cast.a(), shift);
    }

    /**
     * 자기 알림만은 바뀐다(2026-10-31 사용자) — 앱처럼 그 사람의 근무 알림만. 반영 규칙은 평소대로다: 알림은 설정 칸이라(2026-09-24 "새 칸은 묻는다")
     * 자동 모드·확신 99여도 카드이고, 누르면 그 사람의 근무 알림만 바뀐다 — 근무의 내용(이름·시각)과 다른 사람의 근무 알림은 그대로다.
     */
    @Test
    void aMemberChangesOnlyTheirOwnShiftReminderThroughTheUsualCard() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        UUID mine = shiftOf(roster, cast.b());
        UUID leaders = shiftOf(roster, cast.a());
        JsonNode before = read(cast.b(), "/v1/schedules/" + mine);
        JsonNode leadersBefore = read(cast.a(), "/v1/schedules/" + leaders);

        Tried tried = tryToUpdate(cast.b(), "근무 10분 전에 알려 줘", "\"reminders\":[\"10\"]");

        assertThat(tried.result())
                .as(tried.result())
                .doesNotContain("ROSTER_SHIFT")
                .contains("\"type\":\"UPDATE\"");
        JsonNode cards = json.readTree(get("/v1/interpretation-jobs/" + tried.job() + "/proposals", as(cast.b()))
                .getBody());
        assertThat(cards.size()).as("평소처럼 카드 하나: " + cards).isEqualTo(1);
        assertThat(read(cast.b(), "/v1/schedules/" + mine).path("reminderMinutesBeforeList"))
                .as("누르기 전에는 그대로")
                .isEqualTo(before.path("reminderMinutesBeforeList"));
        ResponseEntity<String> accepted =
                post("/v1/schedule-proposals/" + cards.get(0).path("id").asText() + "/accept", as(cast.b()), "{}");
        assertThat(accepted.getStatusCode().is2xxSuccessful())
                .as(accepted.getBody())
                .isTrue();
        assertThat(json.readTree(accepted.getBody()).path("failures").size())
                .as(accepted.getBody())
                .isZero();

        JsonNode after = read(cast.b(), "/v1/schedules/" + mine);
        assertThat(after.path("reminderMinutesBeforeList").toString())
                .as(after.toString())
                .isEqualTo("[10]");
        assertThat(after.path("title")).isEqualTo(before.path("title"));
        assertThat(after.path("startAt")).isEqualTo(before.path("startAt"));
        assertThat(read(cast.a(), "/v1/schedules/" + leaders).path("reminderMinutesBeforeList"))
                .as("다른 사람의 근무 알림은 그대로")
                .isEqualTo(leadersBefore.path("reminderMinutesBeforeList"));
    }

    /** 알림에 다른 칸(시각)이 섞이면 지금처럼 ROSTER_SHIFT — 알림도 시각도 바뀌지 않는다. */
    @Test
    void aReminderMixedWithATimeChangeOnAShiftIsStillRefused() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        UUID shift = shiftOf(roster, cast.b());
        JsonNode before = read(cast.b(), "/v1/schedules/" + shift);

        String result = tryToUpdate(cast.b(), "근무 9시로 옮기고 10분 전에 알려 줘", "\"reminders\":[\"10\"],\"new_time\":\"09:00\"")
                .result();

        assertThat(result)
                .as(result)
                .contains("\"not_proposed\":\"ROSTER_SHIFT\"")
                .contains("근무 바꾸기");
        JsonNode after = read(cast.b(), "/v1/schedules/" + shift);
        assertThat(after.path("reminderMinutesBeforeList")).isEqualTo(before.path("reminderMinutesBeforeList"));
        assertThat(after.path("startAt")).isEqualTo(before.path("startAt"));
        assertNothingChanged(cast.b(), shift);
    }

    /** 앱의 일정 수정·지우기 — 근무는 멤버에게도 모임장에게도 403 SCHEDULE_READ_ONLY이고 그대로다. */
    @Test
    void theScheduleEndpointsRefuseAShiftForTheMemberAndTheLeader() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        for (UUID person : List.of(cast.b(), cast.a())) {
            UUID shift = shiftOf(roster, person);
            JsonNode before = read(person, "/v1/schedules/" + shift);

            ResponseEntity<String> patched =
                    send(person, HttpMethod.PATCH, "/v1/schedules/" + shift, "{\"title\":\"쉬는 날\"}");
            ResponseEntity<String> deleted = send(person, HttpMethod.DELETE, "/v1/schedules/" + shift, null);

            assertThat(patched.getStatusCode()).as(patched.getBody()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(code(patched)).isEqualTo("SCHEDULE_READ_ONLY");
            assertThat(deleted.getStatusCode()).as(deleted.getBody()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(code(deleted)).isEqualTo("SCHEDULE_READ_ONLY");
            assertThat(read(person, "/v1/schedules/" + shift).path("title")).isEqualTo(before.path("title"));
        }
    }

    /**
     * 남아 있던 카드 — 지우기 제안을 받아 둔 일정이 그 뒤 근무가 되었다(이 문이 생기기 전의 카드와 같은 자리). 눌러도 지워지지 않는다: 수락의 반영이 근무를
     * 막는다. 해석 길은 근무를 대상으로 새 카드를 만들지도 않는다({@code NOTHING_TO_CHANGE}).
     */
    @Test
    void aStaleCardTargetingAShiftCannotBeConfirmed() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        UUID shift = shiftOf(roster, cast.b());
        assertThat(cancelCardFor(cast.b(), shift)).as("근무로는 카드가 생기지 않는다").isEmpty();
        UUID later = UUID.fromString(personalSchedule(cast.b(), "곧 근무가 될 일정"));
        List<ScheduleProposal> stale = cancelCardFor(cast.b(), later);
        assertThat(stale).hasSize(1);
        // 근무가 되었다 — 근무의 모임 칸을 그대로 옮겨 적고(모임 일정의 짝 제약을 함께 맞춘다), 게시본 칸(빠진 칸)과 근무 줄이 이 일정을 가리키게
        // 한다(재설계 PR-C: 근무표 일정은 게시본 칸이 가리키는 일정이다).
        List<String> columns = jdbc.queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_name = 'schedules'"
                        + " AND column_name LIKE 'team%'",
                String.class);
        String copied = String.join(
                ", ",
                columns.stream().map(column -> column + " = shift." + column).toList());
        jdbc.update(
                "UPDATE schedules s SET " + copied + " FROM schedules shift WHERE s.id = ? AND shift.id = ?",
                later,
                shift);
        jdbc.update(
                """
                INSERT INTO roster_cells (id, roster_id, user_id, work_date, shift_type_id, position_id, origin, schedule_id,
                                          retired_at, created_at, updated_at)
                SELECT gen_random_uuid(), roster_id, user_id, work_date, shift_type_id, position_id, origin, ?, now(), now(), now()
                  FROM roster_cells WHERE schedule_id = ?
                """,
                later,
                shift);
        jdbc.update(
                """
                INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)
                SELECT ?, f.shift_type_id, NULL, (s.start_at AT TIME ZONE s.timezone)::date
                  FROM schedule_shifts f, schedules s WHERE f.schedule_id = ? AND s.id = ?
                """,
                later,
                shift,
                later);

        ResponseEntity<String> accepted =
                post("/v1/schedule-proposals/" + stale.getFirst().id() + "/accept", as(cast.b()), "{}");

        boolean refused = !accepted.getStatusCode().is2xxSuccessful()
                || json.readTree(accepted.getBody()).path("failures").size() > 0;
        assertThat(refused)
                .as(accepted.getStatusCode() + " " + accepted.getBody())
                .isTrue();
        assertThat(jdbc.queryForObject("SELECT deleted_at IS NULL FROM schedules WHERE id = ?", Boolean.class, later))
                .as("근무는 그대로")
                .isTrue();
    }

    private List<ScheduleProposal> cancelCardFor(UUID user, UUID target) throws Exception {
        try {
            return scheduleInterpretationService.proposeForAgent(
                    user,
                    null,
                    null,
                    "근무 빼 줘",
                    new AgentPlannedEvent(
                            json.readTree("{\"action\":\"CANCEL\",\"confidence\":0.99}"),
                            Optional.of(target),
                            Optional.empty(),
                            Optional.empty(),
                            false),
                    "agent:schedule",
                    "agent");
        } catch (com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException nothing) {
            return List.of();
        }
    }

    /** 모임장이 남(B)의 근무를 바꾸는 길은 근무표 칸 카드이고, 자동 모드·확신 100이어도 바로 하지 않는다. */
    @Test
    void theLeadersCellChangeToSomeoneElsesShiftIsAlwaysACard() throws Exception {
        Cast cast = cast();
        String roster = published(cast);
        automatic(cast.a());
        String before = read(cast.a(), "/v1/rosters/" + roster + "/published")
                .get("assignments")
                .toString();

        model.then(request -> calls(call("ask_roster", "{\"task\":\"민지 첫날 근무 빼 줘\"}")))
                .then(request -> calls(call(
                        "propose_roster_cells",
                        "{\"edit\":\"CLEAR\",\"name\":\"" + nicknameOf(cast.b()) + "\",\"date\":\"" + start
                                + "\",\"confidence\":100}")))
                .then(request -> AgentModelReply.answer("칸 카드"))
                .then(request -> AgentModelReply.answer("아래 카드에서 확인해 주세요."));
        runInterpretationJob.run(UUID.fromString(submit(cast.a(), "민지 첫날 근무 빼 줘")));

        assertThat(jdbc.queryForList(
                        "SELECT status FROM ai_pending_actions WHERE user_id = ? AND kind = 'roster_cells'",
                        String.class,
                        cast.a()))
                .containsExactly("PENDING");
        assertThat(read(cast.a(), "/v1/rosters/" + roster + "/published")
                        .get("assignments")
                        .toString())
                .as("누르기 전에는 게시본 그대로")
                .isEqualTo(before);
        assertThat(status(cast.b(), "/v1/schedules/" + shiftOf(roster, cast.b())))
                .isEqualTo(HttpStatus.OK);
    }

    // ---- 돕는 것 ----

    /** 자동 모드에서 안내 → 일정 에이전트: 목록 → 근무를 지우기·옮기기(확신 99) → 답. 두 도구의 결과를 돌려준다. */
    private List<String> tryToCancelAndMove(UUID user, String said) {
        automatic(user);
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"" + said + "\"}")))
                .then(request -> calls(
                        call("list_schedules", "{\"from\":\"" + start + "\",\"to\":\"" + start.plusDays(13) + "\"}")))
                .then(request -> {
                    String ref = refStartingWith(request, "오픈");
                    return calls(
                            call("propose_cancel", "{\"schedule\":\"" + ref + "\",\"confidence\":99}"),
                            call(
                                    "propose_update",
                                    "{\"schedule\":\"" + ref + "\",\"new_time\":\"09:00\",\"confidence\":99}"));
                })
                .then(request -> AgentModelReply.answer("근무 바꾸기로 해 주세요"))
                .then(request -> AgentModelReply.answer("근무는 근무 바꾸기로 바꿀 수 있어요."));
        String job = submit(user, said);
        runInterpretationJob.run(UUID.fromString(job));
        List<AgentModelRequest> requests = model.requests();
        var messages = requests.get(3).messages();
        try {
            JsonNode made = json.readTree(get("/v1/interpretation-jobs/" + job + "/proposals", as(user))
                    .getBody());
            assertThat(made.size()).as("카드도 자동 반영도 없다: " + made).isZero();
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
        return List.of(
                messages.get(messages.size() - 2).text(), messages.getLast().text());
    }

    /** 자동 모드에서 안내 → 일정 에이전트: 목록 → 근무 바꾸기(확신 99, 칸은 {@code fields}) → 답. 도구의 결과를 돌려준다. */
    private Tried tryToUpdate(UUID user, String said, String fields) {
        automatic(user);
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"" + said + "\"}")))
                .then(request -> calls(
                        call("list_schedules", "{\"from\":\"" + start + "\",\"to\":\"" + start.plusDays(13) + "\"}")))
                .then(request -> calls(call(
                        "propose_update",
                        "{\"schedule\":\"" + refStartingWith(request, "오픈") + "\"," + fields + ",\"confidence\":99}")))
                .then(request -> AgentModelReply.answer("알림"))
                .then(request -> AgentModelReply.answer("근무 알림을 바꿨어요."));
        String job = submit(user, said);
        runInterpretationJob.run(UUID.fromString(job));
        var messages = model.requests().get(3).messages();
        return new Tried(messages.getLast().text(), job);
    }

    private record Tried(String result, String job) {}

    private void assertNothingChanged(UUID user, UUID shift) throws Exception {
        JsonNode now = read(user, "/v1/schedules/" + shift);
        assertThat(now.path("title").asText()).startsWith("오픈");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ai_pending_actions WHERE user_id = ? AND status = 'PENDING'",
                        Integer.class,
                        user))
                .isZero();
    }

    private UUID shiftOf(String roster, UUID user) {
        return jdbc.queryForObject(
                "SELECT s.id FROM roster_cells c JOIN schedules s ON s.id = c.schedule_id"
                        + " WHERE c.roster_id = ?::uuid AND s.user_id = ? AND s.deleted_at IS NULL ORDER BY s.start_at LIMIT 1",
                UUID.class,
                roster,
                user);
    }

    private void automatic(UUID user) {
        ResponseEntity<String> patched = send(
                user,
                HttpMethod.PATCH,
                "/v1/me/automation-settings",
                "{\"defaultMode\":\"AUTOMATIC\",\"minimumConfidence\":0.85}");
        assertThat(patched.getStatusCode().is2xxSuccessful())
                .as(patched.getBody())
                .isTrue();
    }

    private String refStartingWith(AgentModelRequest request, String prefix) {
        try {
            for (JsonNode item :
                    json.readTree(request.messages().getLast().text()).path("items")) {
                if (item.path("title").asText().startsWith(prefix)) {
                    return item.path("ref").asText();
                }
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalStateException(wrong);
        }
        throw new IllegalStateException(
                "not listed: " + prefix + " in " + request.messages().getLast().text());
    }

    private static AgentModelReply calls(ToolCall... calls) {
        return AgentModelReply.calls(calls);
    }

    private ToolCall call(String name, String arguments) {
        try {
            return new ToolCall(UUID.randomUUID().toString(), name, json.readTree(arguments));
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalArgumentException(wrong);
        }
    }

    private String submit(UUID user, String text) {
        ResponseEntity<String> sent = post("/v1/schedule-interpretations", as(user), "{\"text\":\"" + text + "\"}");
        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        Matcher matcher = JOB_ID.matcher(sent.getBody());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }
}
