package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.ConnectionCallback;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationImage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationImageResolver;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;

/**
 * 사진 이어 찾기(2026-11-02, 기획 omni-photo-continue) — 실제 HTTP·도구·관문·제안 규칙·DB에 모델만 대역이다(실제 AI 서비스는 부르지 않는다).
 * 사진 주소만 가짜로 낸다 — 내 것이고 올리기를 마친 사진만 풀리는 규칙은 운영과 같다.
 *
 * <ul>
 *   <li>사진에 일정이 33개면 15 → [남은 일정 찾기] 15 → 다시 3이고, 마지막 턴에는 버튼이 없다
 *   <li>한 요청은 한 번만 이어 찾는다 — 두 번째·동시에 두 번은 409 {@code ALREADY_CONTINUED}
 *   <li>기준 없음 409, 사진 없음 409(한도 그대로), 남의 요청 404, 글과 함께 400, 한도 다 씀 402
 * </ul>
 */
@Import({AgentE2EConfig.class, PhotoContinueE2ETest.Photos.class})
class PhotoContinueE2ETest extends RosterE2ESupport {
    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");
    private static final String ASKED = "사진 속 학원 일정 다 넣어 줘";
    /** 사진에 든 일정 — 12월 1일부터 하루 하나씩 33개(1월 2일까지). */
    private static final int IN_PHOTO = 33;

    @Autowired
    private ReplayingAgentModel model;

    @Autowired
    private RunInterpretationJob runInterpretationJob;

    /** 사진 주소만 가짜다. 내 것이고 올리기를 마친 사진만 푸는 것은 운영의 풀이와 같다. */
    @TestConfiguration
    static class Photos {
        @Bean
        @Primary
        InterpretationImageResolver fakeAddressImageResolver(AssetRepository assets) {
            return (userId, objectKeys) -> objectKeys.stream()
                    .map(objectKey -> assets.findByObjectKeyAndUserId(objectKey, userId)
                            .filter(asset -> asset.status() == AssetStatus.UPLOADED)
                            .orElseThrow(AssetNotFoundException::byObjectKey))
                    .map(asset -> new InterpretationImage(asset.id(), URI.create("https://photos.test/" + asset.id())))
                    .toList();
        }
    }

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    @DisplayName("사진의 33개는 15 → 이어 찾기 15 → 다시 3이 되고, 버튼은 이어 찾지 않은 마지막 턴에만 남는다")
    void thirtyThreeSchedulesInAPhotoComeAsFifteenFifteenAndThree() throws Exception {
        UUID alice = person("앨리스");
        List<String> photos = List.of(photo(alice), photo(alice));

        String first = photoTurn(alice, photos);

        assertThat(made(alice, first)).isEqualTo(15);
        assertThat(model.requests().getFirst().messages().getLast().text()).endsWith("(photos attached: 2)");
        JsonNode firstTurn = turn(alice, first);
        assertThat(firstTurn.path("canContinue").asBoolean()).isTrue();
        assertThat(firstTurn.path("continuesRequestId").isNull()).isTrue();

        String second = continued(alice, first);

        // 안내가 받은 글은 앞 요청의 글 + 사진 수 + 기준 한 줄이다.
        assertThat(model.requests().getFirst().messages().getLast().text())
                .startsWith(ASKED)
                .contains("(photos attached: 2)")
                .endsWith(
                        "(continue: only schedules starting at or after 2026-12-15T10:00; earlier ones were already made)");
        // 모델이 33개를 다시 내도 앞의 14개와 기준 시각에 이미 만든 하나는 코드가 버린다.
        JsonNode result = toolResultOf(2);
        assertThat(result.path("skipped").findValuesAsText("reason"))
                .hasSize(15)
                .containsOnly("BEFORE_CURSOR");
        assertThat(result.path("proposed").asInt()).isEqualTo(15);
        assertThat(result.path("made_until").asText()).isEqualTo("2026-12-30T10:00");
        assertThat(startDays(alice, second)).containsExactlyElementsOf(days(16, 30));
        JsonNode secondTurn = turn(alice, second);
        assertThat(secondTurn.path("continuesRequestId").asText()).isEqualTo(first);
        assertThat(secondTurn.path("messages").get(0).path("imageCount").asInt())
                .isEqualTo(2);
        assertThat(secondTurn.path("canContinue").asBoolean()).isTrue();
        assertThat(turn(alice, first).path("canContinue").asBoolean()).isFalse();

        String third = continued(alice, second);

        assertThat(made(alice, third)).isEqualTo(3);
        assertThat(toolResultOf(2).has("more")).isFalse();
        assertThat(turn(alice, third).path("canContinue").asBoolean()).isFalse();
        assertThat(turn(alice, second).path("canContinue").asBoolean()).isFalse();
        assertThat(turn(alice, third).path("continuesRequestId").asText()).isEqualTo(second);
    }

    @Test
    @DisplayName("한 요청은 한 번만 이어 찾는다 — 다시 누르면 409, 두 기기가 동시에 누르면 하나만 받는다")
    void aRequestIsContinuedOnlyOnce() throws Exception {
        UUID alice = person("앨리스");
        String first = photoTurn(alice, List.of(photo(alice)));

        List<ResponseEntity<String>> raced = race(alice, first, 4);

        assertThat(raced.stream().filter(sent -> sent.getStatusCode() == HttpStatus.ACCEPTED))
                .hasSize(1);
        for (ResponseEntity<String> sent : raced) {
            if (sent.getStatusCode() != HttpStatus.ACCEPTED) {
                assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(code(sent)).isEqualTo("ALREADY_CONTINUED");
            }
        }
        ResponseEntity<String> again = continueFrom(alice, first);
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(again)).isEqualTo("ALREADY_CONTINUED");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM interpretation_jobs WHERE continues_request_id = ?::uuid",
                        Integer.class,
                        first))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("다 만든 사진 요청은 이어 찾을 것이 없다 — 409 CONTINUATION_NOT_AVAILABLE")
    void aRequestWithNothingLeftCannotBeContinued() throws Exception {
        UUID alice = person("앨리스");
        String job = photoTurn(alice, List.of(photo(alice)), 10);

        assertThat(turn(alice, job).path("canContinue").asBoolean()).isFalse();
        ResponseEntity<String> sent = continueFrom(alice, job);
        assertThat(sent.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(sent)).isEqualTo("CONTINUATION_NOT_AVAILABLE");
    }

    @Test
    @DisplayName("사진이 지워졌으면 409 PHOTO_UNAVAILABLE — 요청을 만들지 않고 한도도 깎지 않는다")
    void deletedPhotosRefuseTheContinuationWithoutUsingTheQuota() throws Exception {
        UUID alice = person("앨리스");
        String gone = photo(alice);
        String first = photoTurn(alice, List.of(photo(alice), gone));
        jdbc.update("DELETE FROM assets WHERE object_key = ?", gone);
        int charged = charged(alice);

        ResponseEntity<String> sent = continueFrom(alice, first);

        assertThat(sent.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(sent)).isEqualTo("PHOTO_UNAVAILABLE");
        assertThat(charged(alice)).isEqualTo(charged);
        assertThat(turn(alice, first).path("canContinue").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("남의 요청은 404, 글을 함께 보내면 400이다")
    void someoneElsesRequestIsNotFoundAndTextIsRefused() throws Exception {
        UUID alice = person("앨리스");
        UUID bob = person("밥");
        String first = photoTurn(alice, List.of(photo(alice)));

        assertThat(continueFrom(bob, first).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<String> withText = post(
                "/v1/schedule-interpretations",
                as(alice),
                "{\"continueFrom\":\"" + first + "\",\"text\":\"나머지도 넣어 줘\"}");
        assertThat(withText.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(turn(alice, first).path("canContinue").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("한도를 다 썼으면 보통 요청처럼 붙잡힌다(402) — 붙잡힌 것도 한 번 이은 것이다")
    void aSpentMonthHoldsTheContinuation() throws Exception {
        UUID alice = person("앨리스");
        String first = photoTurn(alice, List.of(photo(alice)));
        jdbc.update(
                "INSERT INTO interpretation_jobs (id, user_id, input_source, status, attempts, retry_depth, created_at,"
                        + " charged_at, accepts_step_edits, accepts_renames)"
                        + " SELECT gen_random_uuid(), user_id, input_source, 'DONE', 1, 0, created_at, now(), false, false"
                        + " FROM interpretation_jobs, generate_series(1, 400) WHERE id = ?::uuid",
                first);

        ResponseEntity<String> sent = continueFrom(alice, first);

        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        assertThat(code(sent)).isEqualTo("MONTHLY_INTERPRETATION_LIMIT");
        assertThat(jdbc.queryForObject(
                        "SELECT status FROM interpretation_jobs WHERE continues_request_id = ?::uuid",
                        String.class,
                        first))
                .isEqualTo("HELD");
        assertThat(code(continueFrom(alice, first))).isEqualTo("ALREADY_CONTINUED");
    }

    @Test
    @DisplayName("실패한 이어 찾기를 다시 보내면 같은 앞 요청을 이어 기준 이후만 만든다 — 앞 턴의 15개를 또 만들지 않는다")
    void retryingAFailedContinuationMakesOnlyTheRest() throws Exception {
        UUID alice = person("앨리스");
        String first = photoTurn(alice, List.of(photo(alice), photo(alice)));
        String failed = submittedContinuation(alice, first);
        jdbc.update(
                "UPDATE interpretation_jobs SET status = 'FAILED', failure_reason = 'PROVIDER_FAILED', finished_at = now()"
                        + " WHERE id = ?::uuid",
                failed);
        assertThat(turn(alice, first).path("canContinue").asBoolean()).isTrue();

        script(IN_PHOTO);
        ResponseEntity<String> sent = post("/v1/interpretation-jobs/" + failed + "/retry", as(alice), "{}");
        assertThat(sent.getStatusCode().is2xxSuccessful()).as(sent.getBody()).isTrue();
        String retried = json.readTree(sent.getBody()).path("jobId").asText();
        runInterpretationJob.run(UUID.fromString(retried));

        JsonNode result = toolResultOf(2);
        assertThat(result.path("skipped").findValuesAsText("reason"))
                .hasSize(15)
                .containsOnly("BEFORE_CURSOR");
        assertThat(startDays(alice, retried)).containsExactlyElementsOf(days(16, 30));
        assertThat(jdbc.queryForObject(
                        "SELECT continues_request_id::text FROM interpretation_jobs WHERE id = ?::uuid",
                        String.class,
                        retried))
                .isEqualTo(first);
        assertThat(turn(alice, first).path("canContinue").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("더 찾지 못하고 끝난 이어 찾기를 다시 보내면 409 ALREADY_CONTINUED — 이미 이은 것이다")
    void retryingAContinuationThatFoundNothingIsRefused() throws Exception {
        UUID alice = person("앨리스");
        String first = photoTurn(alice, List.of(photo(alice)));
        String nothing = submittedContinuation(alice, first);
        jdbc.update(
                "UPDATE interpretation_jobs SET status = 'NO_SCHEDULE', failure_reason = 'NOTHING_TO_CHANGE',"
                        + " finished_at = now() WHERE id = ?::uuid",
                nothing);
        int charged = charged(alice);

        ResponseEntity<String> sent = post("/v1/interpretation-jobs/" + nothing + "/retry", as(alice), "{}");

        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(sent)).isEqualTo("ALREADY_CONTINUED");
        assertThat(charged(alice)).isEqualTo(charged);
    }

    @Test
    @DisplayName("받은 뒤 돌기 전에 앞 요청이 지워졌으면 모델을 부르지 않고 빈손(PHOTO_UNAVAILABLE)이다 — 앞 턴의 15개를 처음부터 또 만들지 않는다")
    void aContinuationWhosePreviousRequestWasDeletedBeforeItRanMakesNothing() throws Exception {
        UUID alice = person("앨리스");
        String first = photoTurn(alice, List.of(photo(alice), photo(alice)));
        String continuation = submittedContinuation(alice, first);
        deleteKeepingTheLink(first);
        script(IN_PHOTO);

        runInterpretationJob.run(UUID.fromString(continuation));

        assertThat(model.requests()).isEmpty();
        assertThat(made(alice, continuation)).isZero();
        JsonNode turn = turn(alice, continuation);
        assertThat(turn.path("status").asText()).isEqualTo("NO_SCHEDULE");
        assertThat(turn.path("failureReason").asText()).isEqualTo("PHOTO_UNAVAILABLE");
        assertThat(turn.path("canContinue").asBoolean()).isFalse();
    }

    /**
     * 앞 요청 줄을 지우되 이어 찾은 요청의 링크는 그대로 둔다 — 실행이 잡을 읽은 뒤 앞 요청이 지워진 때(링크가 아직 비지 않았다)를 만든다. 외래 키의
     * {@code ON DELETE SET NULL}은 이 연결에서만 잠깐 끈다. 앞 요청에 딸린 줄은 따로 지운다.
     */
    private void deleteKeepingTheLink(String job) {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET session_replication_role = replica");
                try {
                    statement.executeUpdate(
                            "DELETE FROM interpretation_jobs WHERE id = '" + UUID.fromString(job) + "'");
                } finally {
                    statement.execute("SET session_replication_role = DEFAULT");
                }
            }
            return null;
        });
        for (String child :
                List.of("interpretation_job_messages", "interpretation_job_views", "interpretation_job_answers")) {
            jdbc.update("DELETE FROM " + child + " WHERE job_id = ?::uuid", job);
        }
    }

    /** 이어 찾기를 받기만 하고 돌리지 않는다. */
    private String submittedContinuation(UUID user, String original) {
        ResponseEntity<String> sent = continueFrom(user, original);
        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        Matcher matcher = JOB_ID.matcher(sent.getBody());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    /** 사진 한 장 — 내 것이고 올리기를 마쳤다. */
    private String photo(UUID owner) {
        UUID asset = UUID.randomUUID();
        String key = "interpretations/" + owner + "/" + asset + ".jpg";
        jdbc.update(
                "INSERT INTO assets (id, user_id, type, object_key, mime_type, status)"
                        + " VALUES (?, ?, 'IMAGE', ?, 'image/jpeg', 'UPLOADED')",
                asset,
                owner,
                key);
        return key;
    }

    private String photoTurn(UUID user, List<String> photos) {
        return photoTurn(user, photos, IN_PHOTO);
    }

    /** 사진 요청 한 턴 — 안내 → (ask_schedule) 일정 에이전트 → (사진의 일정 전부를 propose_creates 한 번) → 말 답 → 안내의 말 답. */
    private String photoTurn(UUID user, List<String> photos, int inPhoto) {
        script(inPhoto);
        ResponseEntity<String> sent = post(
                "/v1/schedule-interpretations",
                as(user),
                "{\"text\":\"" + ASKED + "\",\"objectKeys\":" + json.valueToTree(photos) + "}");
        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        return run(sent);
    }

    /** [남은 일정 찾기] 한 턴 — 모델은 사진의 일정을 다시 처음부터 전부 낸다(거르는 것은 코드다). */
    private String continued(UUID user, String original) {
        script(IN_PHOTO);
        ResponseEntity<String> sent = continueFrom(user, original);
        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        return run(sent);
    }

    private void script(int inPhoto) {
        model.reset();
        ArrayNode items = json.createArrayNode();
        LocalDate day = LocalDate.of(2026, 12, 1);
        for (int i = 0; i < inPhoto; i++) {
            items.add(json.createObjectNode()
                    .put("title", "E2E 학원 " + day)
                    .put("start", day + "T10:00")
                    .put("confidence", 90));
            day = day.plusDays(1);
        }
        ObjectNode arguments = json.createObjectNode();
        arguments.set("items", items);
        model.then(request -> AgentModelReply.calls(new ToolCall(
                        UUID.randomUUID().toString(),
                        "ask_schedule",
                        json.createObjectNode()
                                .put("task", request.messages().getLast().text()))))
                .then(request ->
                        AgentModelReply.calls(new ToolCall(UUID.randomUUID().toString(), "propose_creates", arguments)))
                .then(request -> AgentModelReply.answer("만들었어요"))
                .then(request -> AgentModelReply.answer("일정을 제안했어요."));
    }

    private ResponseEntity<String> continueFrom(UUID user, String original) {
        return post(
                "/v1/schedule-interpretations",
                as(user),
                "{\"clientMessageId\":\"" + UUID.randomUUID() + "\",\"continueFrom\":\"" + original + "\"}");
    }

    private String run(ResponseEntity<String> sent) {
        Matcher matcher = JOB_ID.matcher(sent.getBody());
        assertThat(matcher.find()).isTrue();
        String job = matcher.group(1);
        runInterpretationJob.run(UUID.fromString(job));
        return job;
    }

    /** 같은 요청을 {@code devices}대가 한꺼번에 이어 찾는다. */
    private List<ResponseEntity<String>> race(UUID user, String original, int devices) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(devices);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<ResponseEntity<String>>> sent = new ArrayList<>();
            for (int i = 0; i < devices; i++) {
                Callable<ResponseEntity<String>> press = () -> {
                    start.await();
                    return continueFrom(user, original);
                };
                sent.add(pool.submit(press));
            }
            start.countDown();
            List<ResponseEntity<String>> answers = new ArrayList<>();
            for (Future<ResponseEntity<String>> each : sent) {
                answers.add(each.get());
            }
            return answers;
        } finally {
            pool.shutdownNow();
        }
    }

    /** 일정 에이전트의 말 답 요청({@code n}번째, 0부터)이 받은 마지막 도구 결과. */
    private JsonNode toolResultOf(int request) throws Exception {
        List<AgentMessage> messages = model.requests().get(request).messages();
        return json.readTree(messages.getLast().text());
    }

    private JsonNode turn(UUID user, String job) throws Exception {
        for (JsonNode turn : read(user, "/v1/ai-conversation").path("content")) {
            if (job.equals(turn.path("requestId").asText())) {
                return turn;
            }
        }
        throw new AssertionError("no turn " + job);
    }

    private int made(UUID user, String job) throws Exception {
        return startDays(user, job).size();
    }

    private List<Integer> startDays(UUID user, String job) throws Exception {
        List<Integer> found = new ArrayList<>();
        for (JsonNode proposal : read(user, "/v1/interpretation-jobs/" + job + "/proposals")) {
            String start = proposal.path("proposedSchedule").path("startAt").asText();
            LocalDate day = java.time.OffsetDateTime.parse(start)
                    .atZoneSameInstant(SEOUL)
                    .toLocalDate();
            found.add(day.getYear() == 2026 ? day.getDayOfMonth() : 31 + day.getDayOfMonth());
        }
        found.sort(Integer::compare);
        return found;
    }

    private static List<Integer> days(int from, int to) {
        List<Integer> values = new ArrayList<>();
        for (int i = from; i <= to; i++) {
            values.add(i);
        }
        return values;
    }

    private int charged(UUID user) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM interpretation_jobs WHERE user_id = ? AND charged_at IS NOT NULL",
                Integer.class,
                user);
    }
}
