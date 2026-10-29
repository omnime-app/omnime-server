package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.app.api.config.SubmitInterpretation;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.DeviceContext;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobQueue;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationTextLimit;
import com.jaeychoi.omnime.domain.interpretation.job.MessageMention;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.MemoRepository;
import com.jaeychoi.omnime.domain.memo.TakeMemos;
import com.jaeychoi.omnime.support.common.AfterCommit;

/**
 * 메모를 골라 AI에 보내는 길을 실제 HTTP · 실제 Postgres로 두드린다. 인메모리 대역으로는 드러나지 않는 둘 — 두 기기가 같은
 * 메모를 동시에 보낼 때 요청이 하나만 생기는지, 요청 저장이 실패하면 뺀 메모가 되돌아오는지 — 를 본다.
 */
class MemoInterpretationE2ETest extends WithdrawE2ESupport {

    private static final int CONCURRENT_SENDS = 4;

    @Autowired
    private MemoRepository memos;

    @Autowired
    private TakeMemos takeMemos;

    @Autowired
    private InterpretationTextLimit textLimit;

    @Autowired
    private InterpretationJobRepository jobs;

    @Autowired
    private InterpretationJobQueue queue;

    @Autowired
    private AfterCommit afterCommit;

    @Autowired
    private InterpretationQuota quota;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("같은 메모를 동시에 보내면 요청은 하나만 생기고 나머지는 409다")
    void concurrentSendsOfTheSameMemoMakeExactlyOneRequest() throws Exception {
        UUID userId = newUser();
        try {
            Memo memo = write(userId, "내일 민지랑 저녁");
            String token = accessTokenFor(userId);

            List<ResponseEntity<String>> responses = allAtOnce(
                    CONCURRENT_SENDS,
                    () -> post("/v1/schedule-interpretations", bearer(token), "{\"memoIds\":[\"" + memo.id() + "\"]}"));

            assertThat(responses)
                    .filteredOn(response -> response.getStatusCode() == HttpStatus.ACCEPTED)
                    .hasSize(1);
            assertThat(responses)
                    .filteredOn(response -> response.getStatusCode() == HttpStatus.CONFLICT)
                    .hasSize(CONCURRENT_SENDS - 1)
                    .allSatisfy(response -> assertThat(response.getBody()).contains("MEMO_ALREADY_SENT"));
            assertThat(jobCount(userId)).isEqualTo(1);
            assertThat(memos.countByUserId(userId)).isZero();
        } finally {
            purge(userId);
        }
    }

    @Test
    @DisplayName("메모가 없어 409면 한도를 깎지 않고, 보낸 메모는 잠긴 채 요청에 남는다")
    void aConflictChargesNothingAndASentMemoLivesSealedInTheRequest() {
        UUID userId = newUser();
        try {
            Memo memo = write(userId, "내일 강남에서 민지랑 저녁");
            String token = accessTokenFor(userId);

            ResponseEntity<String> conflict = post(
                    "/v1/schedule-interpretations",
                    bearer(token),
                    "{\"memoIds\":[\"" + memo.id() + "\",\"" + UUID.randomUUID() + "\"]}");
            assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(jobCount(userId)).isZero();
            assertThat(memos.countByUserId(userId)).isEqualTo(1);

            assertThat(post(
                                    "/v1/schedule-interpretations",
                                    bearer(token),
                                    "{\"text\":\"3시에\",\"memoIds\":[\"" + memo.id() + "\"]}")
                            .getStatusCode())
                    .isEqualTo(HttpStatus.ACCEPTED);
            byte[] sealed = jdbc.queryForObject(
                    "SELECT memos_enc FROM interpretation_job_messages WHERE user_id = ?", byte[].class, userId);
            assertThat(new String(sealed, java.nio.charset.StandardCharsets.UTF_8))
                    .doesNotContain("강남");
            assertThat(get("/v1/interpretation-jobs", bearer(token)).getBody())
                    .contains("내일 강남에서 민지랑 저녁")
                    .contains(memo.writtenAt().toString());
        } finally {
            purge(userId);
        }
    }

    @Test
    @DisplayName("요청 저장이 실패하면 뺀 메모가 id·글·쓴 시각 그대로 메모장에 돌아온다")
    void putsTheMemosBackWhenTheRequestCannotBeSaved() {
        UUID userId = newUser();
        try {
            Memo memo = write(userId, "내일 민지랑 저녁");
            EnqueueInterpretation failingAfterSave =
                    new EnqueueInterpretation(
                            jobs,
                            queue,
                            afterCommit,
                            quota,
                            new InterpretationTextLimit(anyone -> 100_000),
                            Clock.systemUTC()) {
                        @Override
                        public InterpretationJob enqueueUserSubmitted(
                                UUID user,
                                InterpretationEntryPoint entryPoint,
                                UUID clientMessageId,
                                String text,
                                List<String> objectKeys,
                                List<WrittenNote> sent,
                                List<MessageMention> mentions,
                                Optional<DeviceContext> device,
                                boolean acceptsStepEdits,
                                boolean acceptsRenames) {
                            super.enqueueUserSubmitted(
                                    user,
                                    entryPoint,
                                    clientMessageId,
                                    text,
                                    objectKeys,
                                    sent,
                                    mentions,
                                    device,
                                    acceptsStepEdits,
                                    acceptsRenames);
                            throw new IllegalStateException("the request could not be finished");
                        }
                    };
            SubmitInterpretation submit = new SubmitInterpretation(
                    takeMemos,
                    failingAfterSave,
                    textLimit,
                    new TransactionTemplate(transactionManager),
                    SubmitInterpretation.MentionAccess.ANY);

            assertThatThrownBy(() -> submit.submit(
                            userId,
                            InterpretationEntryPoint.DIRECT,
                            null,
                            "",
                            List.of(),
                            List.of(memo.id()),
                            List.of(),
                            false,
                            false))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(memos.findByIdAndUserId(memo.id(), userId)).contains(memo);
            assertThat(jobCount(userId)).as("저장한 요청도 함께 되돌려진다").isZero();
        } finally {
            purge(userId);
        }
    }

    @Test
    @DisplayName("같은 말을 같은 id로 다시 보내면 같은 요청을 돌려받는다 — 한도는 한 번, 빠진 메모 때문에 409가 나지 않는다")
    void resendingTheSameMessageReturnsTheSameRequest() {
        UUID userId = newUser();
        try {
            Memo memo = write(userId, "내일 민지랑 저녁");
            String token = accessTokenFor(userId);
            String body = "{\"clientMessageId\":\"" + UUID.randomUUID() + "\",\"text\":\"3시에\",\"memoIds\":[\""
                    + memo.id() + "\"]}";

            ResponseEntity<String> first = post("/v1/schedule-interpretations", bearer(token), body);
            ResponseEntity<String> again = post("/v1/schedule-interpretations", bearer(token), body);

            assertThat(first.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            assertThat(again.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            assertThat(jobIdOf(again)).isEqualTo(jobIdOf(first));
            assertThat(jobCount(userId)).isEqualTo(1);
            assertThat(quota.used(userId)).as("다시 보낸 말은 한도를 깎지 않는다").isEqualTo(1);
        } finally {
            purge(userId);
        }
    }

    @Test
    @DisplayName("같은 말을 동시에 보내도 요청은 하나이고 모두 그 요청을 돌려받는다")
    void concurrentResendsOfTheSameMessageMakeExactlyOneRequest() throws Exception {
        UUID userId = newUser();
        try {
            Memo memo = write(userId, "내일 민지랑 저녁");
            String token = accessTokenFor(userId);
            String body = "{\"clientMessageId\":\"" + UUID.randomUUID() + "\",\"memoIds\":[\"" + memo.id() + "\"]}";

            List<ResponseEntity<String>> responses =
                    allAtOnce(CONCURRENT_SENDS, () -> post("/v1/schedule-interpretations", bearer(token), body));

            assertThat(responses)
                    .allSatisfy(response -> assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED));
            assertThat(responses.stream()
                            .map(MemoInterpretationE2ETest::jobIdOf)
                            .distinct())
                    .hasSize(1);
            assertThat(jobCount(userId)).isEqualTo(1);
            assertThat(quota.used(userId)).isEqualTo(1);
        } finally {
            purge(userId);
        }
    }

    private static String jobIdOf(ResponseEntity<String> response) {
        java.util.regex.Matcher matcher =
                java.util.regex.Pattern.compile("\"jobId\":\"([^\"]+)\"").matcher(response.getBody());
        assertThat(matcher.find()).as(response.getBody()).isTrue();
        return matcher.group(1);
    }

    private Memo write(UUID userId, String text) {
        return memos.saveIfWithinLimit(Memo.write(userId, text, Instant.now()), 100)
                .orElseThrow();
    }

    private int jobCount(UUID userId) {
        return jdbc.queryForObject("SELECT count(*) FROM interpretation_jobs WHERE user_id = ?", Integer.class, userId);
    }

    /** 모두가 같은 순간에 출발하게 만든다. 하나씩 부르면 앞선 요청이 이미 커밋한 뒤라 경합이 일어나지 않는다. */
    private static <T> List<T> allAtOnce(int threads, Callable<T> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return work.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
