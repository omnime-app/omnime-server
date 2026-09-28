package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobQueue;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.PromoteWaitingBundle;

/**
 * AI 대화의 줄 세우기를 실제 HTTP · 실제 Postgres · 실제 Redis로 두드린다 — 앞의 말을 읽는 동안 보낸 말이 한 묶음에 모이고,
 * 앞의 것이 끝나면 그 묶음이 올라가 큐에 실리는지. 워커는 꺼져 있으므로 앞의 요청의 끝은 워커가 적는 것과 같은 저장소 호출로
 * 적고, 올려 보내기는 워커가 부르는 것과 같은 빈을 부른다. 모델은 부르지 않는다.
 */
class ConversationBundleE2ETest extends WithdrawE2ESupport {

    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");
    private static final Pattern STATUS = Pattern.compile("\"status\":\"([^\"]+)\"");

    @Autowired
    private InterpretationJobRepository jobs;

    @Autowired
    private InterpretationJobQueue queue;

    @Autowired
    private InterpretationQuota quota;

    @Autowired
    private PromoteWaitingBundle promoteWaitingBundle;

    @Test
    @DisplayName("앞의 말을 읽는 동안 보낸 말은 한 묶음에 모이고, 앞의 것이 끝나면 묶음째 올라가 큐에 실린다")
    void gathersMessagesWhileThePreviousIsReadAndSendsThemTogetherAfterwards() {
        UUID userId = newUser();
        try {
            String token = accessTokenFor(userId);
            UUID clientMessageId = UUID.randomUUID();

            ResponseEntity<String> first = send(token, "{\"text\":\"내일 3시 회의\"}");
            ResponseEntity<String> second =
                    send(token, "{\"clientMessageId\":\"" + clientMessageId + "\",\"text\":\"장소는 강남\"}");
            ResponseEntity<String> third = send(token, "{\"text\":\"민지도 와\"}");
            ResponseEntity<String> resent =
                    send(token, "{\"clientMessageId\":\"" + clientMessageId + "\",\"text\":\"장소는 강남\"}");

            assertThat(statusOf(first)).isEqualTo("PENDING");
            assertThat(statusOf(second)).isEqualTo("WAITING");
            UUID ahead = UUID.fromString(jobIdOf(first));
            UUID bundle = UUID.fromString(jobIdOf(second));
            assertThat(jobIdOf(third)).isEqualTo(bundle.toString());
            assertThat(jobIdOf(resent)).as("다시 보낸 말은 그 묶음을 돌려받는다").isEqualTo(bundle.toString());
            assertThat(messageCount(bundle)).isEqualTo(2);
            assertThat(quota.used(userId)).as("요청 하나와 묶음 하나").isEqualTo(2);
            assertThat(jdbc.queryForObject(
                            "SELECT queued_at IS NULL FROM interpretation_jobs WHERE id = ?", Boolean.class, bundle))
                    .as("기다리는 동안은 시간 예산이 흐르지 않는다")
                    .isTrue();

            // 워커가 앞의 요청을 끝내고 올려 보낸다.
            assertThat(jobs.claim(ahead, Instant.now())).isTrue();
            jobs.finishNoSchedule(ahead, InterpretationFailureReason.NOT_SCHEDULE_TALK, Instant.now());
            assertThat(promoteWaitingBundle.promote(userId)).isPresent();

            assertThat(statusOf(get("/v1/interpretation-jobs/" + bundle, bearer(token))))
                    .isEqualTo("PENDING");
            assertThat(jdbc.queryForObject(
                            "SELECT queued_at IS NOT NULL FROM interpretation_jobs WHERE id = ?",
                            Boolean.class,
                            bundle))
                    .isTrue();
            assertThat(drainUntil(bundle)).as("커밋 뒤 큐에 실렸다").isTrue();

            ResponseEntity<String> afterPromotion = send(token, "{\"text\":\"하나 더\"}");
            assertThat(statusOf(afterPromotion)).isEqualTo("WAITING");
            assertThat(jobIdOf(afterPromotion)).as("올라간 묶음에는 더 붙지 않고 새 묶음이 된다").isNotEqualTo(bundle.toString());
            assertThat(messageCount(bundle)).isEqualTo(2);
        } finally {
            purge(userId);
        }
    }

    @Test
    @DisplayName("공유하기는 대화가 도는 중에도 모이지 않고 곧바로 간다")
    void aShareNeitherGathersNorWaits() {
        UUID userId = newUser();
        try {
            String token = accessTokenFor(userId);
            send(token, "{\"text\":\"내일 3시 회의\"}");

            ResponseEntity<String> share = send(token, "{\"text\":\"공유한 글\",\"source\":\"share\"}");

            assertThat(statusOf(share)).isEqualTo("PENDING");
        } finally {
            purge(userId);
        }
    }

    private ResponseEntity<String> send(String token, String body) {
        ResponseEntity<String> response = post("/v1/schedule-interpretations", bearer(token), body);
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        return response;
    }

    private int messageCount(UUID jobId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM interpretation_job_messages WHERE job_id = ?", Integer.class, jobId);
    }

    /** 큐는 이 시험 클래스들이 함께 쓰는 Redis라 앞선 시험이 남긴 id가 있을 수 있다. 그 id가 나올 때까지 꺼낸다. */
    private boolean drainUntil(UUID jobId) {
        for (int polled = 0; polled < 200; polled++) {
            Optional<UUID> next = queue.poll(Duration.ofMillis(200));
            if (next.isEmpty()) {
                return false;
            }
            if (next.get().equals(jobId)) {
                return true;
            }
        }
        return false;
    }

    private static String jobIdOf(ResponseEntity<String> response) {
        return group(JOB_ID, response);
    }

    private static String statusOf(ResponseEntity<String> response) {
        return group(STATUS, response);
    }

    private static String group(Pattern pattern, ResponseEntity<String> response) {
        Matcher matcher = pattern.matcher(response.getBody());
        assertThat(matcher.find()).as(response.getBody()).isTrue();
        return matcher.group(1);
    }
}
