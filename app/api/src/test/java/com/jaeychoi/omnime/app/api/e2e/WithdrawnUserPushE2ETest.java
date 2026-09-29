package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventPublisher;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventType;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.SweepInterpretationJobs;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushProvider;

/**
 * <b>탈퇴한 사용자에게 푸시가 나가는가.</b> 답은 이제 "아니다"이고, 그것을 고치기 전과 같은
 * 방아쇠로 확인한다.
 *
 * <p>이 시험은 원래 <b>버그를 재현하던 것</b>이다. 고치기 전에는 아래 세 가지가 전부 반대로
 * 나왔다 — 게이트웨이가 탈퇴자 앞으로 한 통을 받았고, 그 순간 기기 토큰이 그대로 붙어 있었고,
 * 탈퇴한 액세스 토큰으로 새 기기 토큰을 더할 수 있었다.
 *
 * <p>읽어서 짐작하지 않고 운영과 같은 방아쇠를 당긴다 — 잡을 끝난 상태로 저장하고, 실제 탈퇴 API를
 * 부르고, {@code INTERPRETATION_COMPLETED}를 실제 발행 포트로 내보낸다. 그 사건은 Redis를 지나
 * {@code RedisInterpretationEventSubscriber}가 받고 {@code InterpretationResultPushNotifier}가 듣는다 —
 * 운영에서 그 클래스가 사건을 받는 경로와 같다.
 *
 * <p>AI는 부르지 않는다. 워커가 꺼져 있고 끝난 상태는 저장소에 직접 쓴다. 발송도 나가지 않는다 —
 * {@link RecordingPushGateway}가 이음매를 막고 무엇을 보냈을지만 적는다.
 */
class WithdrawnUserPushE2ETest extends WithdrawE2ESupport {

    /**
     * 발송이 도착하기를 기다리는 <b>상한</b>이다. 대기가 아니다 — {@code awaitUntil}은 50ms마다 보고
     * 조건이 참이면 곧바로 돌아오므로, 이 값을 늘려도 통과하는 실행은 하나도 느려지지 않는다.
     * 늘어나는 것은 <b>실패를 선언하기까지의 시간</b>뿐이다.
     *
     * <p>10초에서 올린 이유는 CI에서 여기가 한 번 터졌기 때문이다. 이 경로는 Redis pub/sub를 건너
     * 구독자까지 가는 비동기 길이고, 러너가 여러 모듈의 시험을 나눠 돌리는 동안에는 그 왕복이
     * 개발 기계보다 훨씬 느려진다. 그때 나는 실패는 "발송이 안 됐다"가 아니라 "아직 안 왔다"인데,
     * 둘은 화면에 같은 모양으로 나타난다.
     *
     * <p>상한을 늘리는 것이 눈감아 주는 것은 아니다. 발송이 정말 안 되면 이 시험은 여전히 실패하고,
     * 다만 그 판정에 30초를 쓴다.
     */
    private static final Duration ARRIVES_WITHIN = Duration.ofSeconds(30);

    /**
     * 발송이 <b>끝내 오지 않는지</b>를 보는 창. 사건은 Redis pub/sub을 지나 구독자에게 닿으므로
     * 곧바로 단정하면 아직 도착하지 않은 것을 "막혔다"로 잘못 읽는다. 살아 있는 사용자에게 같은
     * 사건이 이 창의 몇 분의 일 만에 닿는 것은 아래 대조 시험이 보인다.
     */
    private static final Duration STAYS_QUIET_FOR = Duration.ofSeconds(2);

    @Autowired
    private InterpretationJobRepository jobs;

    @Autowired
    private InterpretationEventPublisher events;

    @Autowired
    private DeviceTokenRepository deviceTokens;

    @Autowired
    private SweepInterpretationJobs sweep;

    @Autowired
    private RecordingPushGateway push;

    /**
     * <b>구독자가 붙기 전에 발행된 사건은 사라진다.</b> Redis pub/sub에는 재생이 없어서, 그렇게 잃은
     * 사건은 아무리 기다려도 오지 않는다 — 상한을 10초에서 30초로 올려도 CI가 같은 자리에서 계속
     * 터진 이유가 그것이다. 기다림이 모자란 것이 아니라 기다릴 것이 없었다.
     *
     * <p><b>더 나쁜 쪽은 "오지 않아야 한다"를 보는 시험들이다.</b> 사건이 사라져도 조용하므로 그
     * 시험들은 통과하는데, 그때의 통과는 아무것도 증명하지 않는다 — 막아서 조용한 것과 잃어서
     * 조용한 것이 같은 모양이다.
     *
     * <p>그래서 시험마다 <b>대조 사건 하나를 먼저 끝까지 통과시킨다.</b> 그것이 닿는 것을 본 뒤라야
     * 이어지는 판정이 뜻을 갖는다. 여기서 실패하면 시험이 아니라 길이 막힌 것이고, 그 말이 그대로
     * 오류에 적힌다.
     */
    @BeforeEach
    void proveTheEventPathIsLive() {
        UUID canary = newUser();
        try {
            registerDeviceToken(accessTokenFor(canary), "e2e-canary-device-token");
            publishUntilDelivered(canary);
        } finally {
            purge(canary);
            push.clear();
        }
    }

    @AfterEach
    void clearRecordedDeliveries() {
        push.clear();
    }

    /**
     * 닿을 때까지 다시 보내되, <b>회차마다 새 잡을 만든다.</b>
     *
     * <p>같은 잡으로 되풀이하면 첫 회차가 남긴 발송 원장이 나머지를 전부 막는다.
     * {@code SendPushNotification}은 보내기 <b>전에</b> 원장을 끊으므로, 그 뒤의 발송이 어떤 이유로든
     * 죽으면 줄만 남고 알림은 사라진다 — 운영에서는 같은 알림이 두 번 뜨지 않게 하는 의도된 성질이고,
     * 실제로 이 자리에서 그 일이 일어났다(원장에 줄 1, 게이트웨이 기록 0). 그때 같은 키로 아무리
     * 다시 보내도 영영 닿지 않는다.
     *
     * <p>잡이 바뀌면 키가 바뀐다. 그래서 이 되풀이는 앞 회차가 남긴 자국에 걸리지 않는다.
     */
    private void publishUntilDelivered(UUID userId) {
        Instant deadline = Instant.now().plus(ARRIVES_WITHIN);
        while (Instant.now().isBefore(deadline)) {
            events.publish(new InterpretationEvent(
                    InterpretationEventType.INTERPRETATION_COMPLETED, userId, saveFinishedJob(userId), null));
            if (waitsUntil(
                    Duration.ofSeconds(1), () -> !push.deliveriesTo(userId).isEmpty())) {
                return;
            }
        }
        Integer ledger =
                jdbc.queryForObject("SELECT count(*) FROM push_deliveries WHERE user_id = ?", Integer.class, userId);
        throw new AssertionError("사건이 게이트웨이까지 닿지 않는다. 발송 원장에 남은 줄 = " + ledger);
    }

    /** 조건이 참이 되면 곧바로 {@code true}, 창이 지나면 {@code false}. 던지지 않는다. */
    private static boolean waitsUntil(Duration window, java.util.function.BooleanSupplier condition) {
        Instant deadline = Instant.now().plus(window);
        while (Instant.now().isBefore(deadline)) {
            if (condition.getAsBoolean()) {
                return true;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        }
        return condition.getAsBoolean();
    }

    @Test
    @DisplayName("탈퇴한 뒤에 발행된 해석 완료 사건은 푸시 게이트웨이까지 닿지 않는다")
    void noPushReachesTheGatewayAfterWithdrawal() {
        UUID userId = newUser();
        try {
            String accessToken = accessTokenFor(userId);
            registerDeviceToken(accessToken, "e2e-withdraw-device-token");

            UUID jobId = saveFinishedJob(userId);

            ResponseEntity<String> withdrawn = delete("/v1/me", bearer(accessToken));
            assertThat(withdrawn.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
            assertThat(deletedAtOf(userId)).isNotNull();

            events.publish(
                    new InterpretationEvent(InterpretationEventType.INTERPRETATION_COMPLETED, userId, jobId, null));

            // 아무 일도 일어나지 않았음은 기다려 봐야만 알 수 있다. 사건이 Redis를 지나 구독자에게
            // 닿는 데 걸리는 시간보다 넉넉히 지켜본다.
            awaitStaysFalse(STAYS_QUIET_FOR, () -> !push.deliveriesTo(userId).isEmpty());

            // 발송 원장도 비어 있어야 한다. 생존 확인이 표를 끊기 전에 오는지가 여기서 갈린다.
            assertThat(deliveryLedgerRowsFor(userId)).isZero();
        } finally {
            purge(userId);
        }
    }

    @Test
    @DisplayName("탈퇴하면 그 계정의 기기 토큰 행이 사라진다")
    void deviceTokensAreGoneAfterWithdrawal() {
        UUID userId = newUser();
        try {
            String accessToken = accessTokenFor(userId);
            registerDeviceToken(accessToken, "e2e-withdraw-surviving-token");

            delete("/v1/me", bearer(accessToken));

            assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                    .as("배달 주소는 기록이 아니다. 남겨 두면 탈퇴한 사람의 잠금 화면에 알림이 뜬다")
                    .isEmpty();
        } finally {
            purge(userId);
        }
    }

    /**
     * <b>탈퇴한 계정의 액세스 토큰은 그 자리에서 죽는다.</b> 예전에는 토큰이 만료(30분)까지 살아, 막는 일을
     * 사용자를 조회하는 유스케이스마다 맡겼고 기기 토큰 등록처럼 조회하지 않는 자리가 새 배달 주소를 더했다.
     * 경계값 시험(2026-09-23)에서 일정 목록 읽기·카테고리·일정 만들기도 통하는 것이 드러나, 요청마다 계정이
     * 살아 있는지 보는 필터(ActiveAccountFilter)로 옮겼다 — 이제 모든 사용자 API가 401이다.
     */
    @Test
    @DisplayName("탈퇴 뒤에는 기기 토큰 등록도 다른 사용자 API와 같이 401이다")
    void registeringADeviceTokenAfterWithdrawalIsRefused() {
        UUID userId = newUser();
        try {
            String accessToken = accessTokenFor(userId);

            delete("/v1/me", bearer(accessToken));

            assertThat(get("/v1/me", bearer(accessToken)).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            ResponseEntity<String> registered = registerDeviceToken(accessToken, "e2e-withdraw-post-token");
            assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                    .isEmpty();
        } finally {
            purge(userId);
        }
    }

    /** 탈퇴하지 않은 사용자와 견주어, 위의 결과가 탈퇴와 무관한 배선 사고가 아님을 못 박는다. */
    @Test
    @DisplayName("탈퇴하지 않은 사용자에게도 같은 사건이 같은 푸시를 만든다")
    void theSameEventReachesALivingUser() {
        UUID userId = newUser();
        try {
            String accessToken = accessTokenFor(userId);
            registerDeviceToken(accessToken, "e2e-living-device-token");

            // 발송이 원장을 먼저 끊고 보내므로, 한 번 보내고 기다리기만 하면 그 사이의 실패가
            // 영영 닿지 않는 상태로 굳는다. 회차마다 새 잡으로 다시 보낸다.
            publishUntilDelivered(userId);

            assertThat(push.deliveriesTo(userId).getFirst().deviceTokens()).containsExactly("e2e-living-device-token");
        } finally {
            purge(userId);
        }
    }

    /**
     * <b>운영에서 실제로 열리는 창.</b> 사용자가 요청을 보내고, 아직 도는 중에 탈퇴하고, 그 잡이
     * 시간 예산을 넘긴다 — 그러면 워커의 정기 스윕이 잡을 {@code FAILED}로 고정하면서
     * {@code INTERPRETATION_COMPLETED}를 스스로 발행한다.
     *
     * <p>이 경로에는 <b>AI 호출이 하나도 없다.</b> 여기서 잡을 끝내는 것은 모델이 아니라 시계이고,
     * 그래서 워커를 끈 채로도 운영과 같은 일이 그대로 일어난다. 잡의 {@code queued_at}만 예산 밖으로
     * 옮겨 두었다 — 운영에서는 5분이 지나면 저절로 그렇게 된다.
     */
    @Test
    @DisplayName("돌던 잡을 남기고 탈퇴하면 워커 스윕이 그 잡을 실패로 고정하되 푸시는 보내지 않는다")
    void theWorkerSweepDoesNotPushToAWithdrawnUser() {
        UUID userId = newUser();
        try {
            String accessToken = accessTokenFor(userId);
            registerDeviceToken(accessToken, "e2e-sweep-device-token");

            // 사용자가 보냈고 워커가 집어 갔다. 아직 끝나지 않았다.
            InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                    userId,
                    InterpretationEntryPoint.DIRECT,
                    new InterpretationMessage(null, "내일 세 시에 만나자", List.of(), List.of(), Instant.now(), null),
                    false,
                    false));
            jobs.claim(job.id(), Instant.now());
            // 시간 예산(기본 5분)을 넘긴 상태. 운영에서는 그냥 기다리면 이렇게 된다.
            jdbc.update("UPDATE interpretation_jobs SET queued_at = NOW() - INTERVAL '1 hour' WHERE id = ?", job.id());

            // 도는 중에 탈퇴한다.
            assertThat(delete("/v1/me", bearer(accessToken)).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

            // 워커가 60초마다 부르는 그 메서드.
            sweep.sweep();

            awaitStaysFalse(STAYS_QUIET_FOR, () -> !push.deliveriesTo(userId).isEmpty());
        } finally {
            purge(userId);
        }
    }

    /**
     * 잡을 끝난 상태로 만든다. <b>{@code NO_SCHEDULE}을 쓰는 이유는 AI도 제안 행도 필요 없기
     * 때문이다</b> — 사용자가 스스로 보낸 잡이면 빈손도 알림이 나간다
     * ({@code InterpretationResultPushNotifier}가 {@code REQUESTED_ANALYSIS}로 가른다).
     */
    private UUID saveFinishedJob(UUID userId) {
        InterpretationJob job = jobs.save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 세 시에 만나자", List.of(), List.of(), Instant.now(), null),
                false,
                false));
        jobs.claim(job.id(), Instant.now());
        jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, Instant.now());
        return job.id();
    }

    private ResponseEntity<String> registerDeviceToken(String accessToken, String token) {
        return post(
                "/v1/me/device-tokens",
                bearer(accessToken),
                """
                {"token":"%s","platform":"IOS","provider":"APNS","environment":"SANDBOX"}
                """
                        .formatted(token));
    }

    private Object deletedAtOf(UUID userId) {
        return jdbc.queryForObject("SELECT deleted_at FROM users WHERE id = ?", Object.class, userId);
    }

    private int deliveryLedgerRowsFor(UUID userId) {
        return jdbc.queryForObject("SELECT count(*) FROM push_deliveries WHERE user_id = ?", Integer.class, userId);
    }
}
