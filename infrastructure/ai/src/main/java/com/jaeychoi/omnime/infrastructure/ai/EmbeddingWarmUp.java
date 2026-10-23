package com.jaeychoi.omnime.infrastructure.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;

import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;

import lombok.extern.slf4j.Slf4j;

/**
 * 기동 직후에 임베딩 모델을 미리 올려 두고, <b>그것이 가라앉을 때까지 readiness를 붙잡는다.</b>
 *
 * <p><b>지연 로딩을 없애는 것이 아니라 그 값을 누가 내는지를 옮기는 것이다.</b> 모델은 처음 쓸 때
 * 준비되고 그 준비는 십수 초가 걸린다(모델 135MB 내려받기 + 토크나이저 + ORT 세션). 아무도 미리
 * 부르지 않으면 그 시간을 <b>사용자의 첫 변경·취소 요청이 낸다</b> — 배포 직후 한 사람이 매번 그
 * 값을 치르고, 같은 기계에서 도는 다른 요청까지 함께 느려진다.
 *
 * <p><b>기동을 막지 않는다.</b> 별도 스레드에서 돌고 실패해도 삼킨다. 빈을 만들 때 모델을 준비하지
 * 않는 이유가 {@link LocalEmbeddingGateway}에 적혀 있다 — 판정기는 없어도 되지만 서버는 떠야 한다.
 * 그 판단을 뒤집지 않으려면 여기도 같은 자리에 서야 한다. 실패하면 예전처럼 첫 요청이 다시 시도한다.
 *
 * <p><b>readiness는 이 준비가 끝나야 UP이다</b>(헬스 그룹 {@code readiness}에 이 빈이 들어 있다). 예전에는
 * 스프링 기동이 끝나는 순간 UP이었고 준비는 그 뒤에 시작했다 — 2026-10-22 배포에서 readiness가 UP이 된
 * 지 8초 뒤 모델이 올라가자마자 앱이 57초 동안 아무 요청도 끝내지 못했다. 배포는 초록불이었다.
 *
 * <p><b>올린 뒤에 한 번 치운다.</b> 그 57초는 모델이 끝난 바로 다음 초에 시작했다. 앱 VM은 램 2GB에 스왑을
 * 늘 쓰고 있어서, 모델이 힙 밖에서 수백 MB를 잡는 순간 힙이 스왑으로 밀리고 그 뒤 첫 GC가 힙 전체를
 * 디스크에서 다시 읽는다(GC 기록으로 확인할 몫이다). 그래서 첫 계산 뒤에 GC를 한 번 부르고 한 번 더
 * 계산해 본 다음 UP을 낸다 — 같은 값을 사용자 요청이 아니라 readiness를 기다리는 배포가 치른다.
 *
 * <p><b>실패하거나 {@link #READINESS_TIMEOUT}을 넘으면 UP이다.</b> 모델 없이도 서버는 떠야 한다는 원칙 그대로다 —
 * 판정은 통과시키고 빈 꼬리표는 채우기 작업이 나중에 채운다. 모델 하나 때문에 배포를 세우지 않는다.
 */
@Slf4j
final class EmbeddingWarmUp implements ApplicationListener<ApplicationReadyEvent>, HealthIndicator {

    /** 무엇을 넣어도 되지만, 실제로 판정하는 것과 같은 결의 한국어 한 줄이 토크나이저까지 데운다. */
    private static final String PROBE = "내일 오후 3시 회의";

    /** 배포는 readiness를 최대 5분 기다린다. 그 안에서 포기하고 UP을 낸다. */
    static final Duration READINESS_TIMEOUT = Duration.ofMinutes(3);

    private final EmbeddingGateway embeddings;
    private final boolean enabled;
    private final Clock clock;

    /** 준비가 끝났는가(성공이든 실패든). 끄면 처음부터 끝난 것이다. */
    private volatile boolean settled;
    /** 기동이 끝난 때. 그 전에는 비어 있다. */
    private volatile Instant readyAt;

    EmbeddingWarmUp(EmbeddingGateway embeddings, boolean enabled) {
        this(embeddings, enabled, Clock.systemUTC());
    }

    EmbeddingWarmUp(EmbeddingGateway embeddings, boolean enabled, Clock clock) {
        this.embeddings = embeddings;
        this.enabled = enabled;
        this.clock = clock;
        this.settled = !enabled;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        started();
        if (!enabled) {
            log.info("embedding warm-up disabled");
            return;
        }
        // 데몬으로 둔다. 준비가 끝나지 않은 채 종료 신호가 와도 그것 때문에 기다리지 않는다.
        Thread.ofPlatform().name("embedding-warmup").daemon(true).start(this::warmUp);
    }

    /** 기동이 끝났다 — 포기 시한({@link #READINESS_TIMEOUT})을 여기서부터 잰다. */
    void started() {
        readyAt = clock.instant();
    }

    /** 데우기 → 한 번 치우기 → 한 번 더 계산. 끝나면(실패해도) readiness를 놓아준다. */
    void warmUp() {
        long startedAt = System.nanoTime();
        try {
            embeddings.embedAll(List.of(PROBE), EmbeddingRole.QUERY);
            long warmed = elapsedMillis(startedAt);
            System.gc();
            embeddings.embedAll(List.of(PROBE), EmbeddingRole.QUERY);
            log.info("embedding model warmed up in {} ms, settled in {} ms", warmed, elapsedMillis(startedAt));
        } catch (RuntimeException failure) {
            // 여기서 실패해도 서버는 멀쩡하다. 첫 요청이 다시 시도하고, 그때도 안 되면 부르는 쪽이
            // "판정할 수 없음"으로 읽어 메시지를 통과시킨다.
            log.warn("embedding warm-up failed, the first request will retry: {}", failure.toString());
        } finally {
            settled = true;
        }
    }

    @Override
    public Health health() {
        if (settled) {
            return Health.up().build();
        }
        Instant since = readyAt;
        if (since != null && Duration.between(since, clock.instant()).compareTo(READINESS_TIMEOUT) > 0) {
            return Health.up().withDetail("warmUp", "timed out").build();
        }
        return Health.outOfService().withDetail("warmUp", "in progress").build();
    }

    private static long elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000;
    }
}
