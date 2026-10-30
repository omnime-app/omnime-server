package com.jaeychoi.omnime.infrastructure.optimization;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;

import lombok.extern.slf4j.Slf4j;

/**
 * 기동 직후 근무표 풀이기의 네이티브 라이브러리를 불러오고 아주 작은 모델을 한 번 푼다 — <b>그것이 끝날 때까지 readiness를 붙잡는다</b>(설계
 * "준비 확인", 헬스 그룹 {@code readiness}의 {@code solverWarmUp}). 첫 계산 요청이 불러오기 값을 치르지 않게 한다.
 *
 * <p><b>실패해도 readiness는 UP이다</b>({@code EmbeddingWarmUp}과 같다) — 근무표 계산 하나 때문에 앱 전체가 트래픽을 못 받으면 안 된다.
 * 대신 health 상세에 {@code solver: DOWN}을 싣고 오류 로그를 남긴다(운영 알림이 잡는다). 그 뒤 계산 요청은 풀지 않고 바로 실패한다
 * ({@link CpSatRosterSolver#available()}). 네이티브 누락·아키텍처 불일치는 배포 직후 드러나므로 여기서 잡는다.
 *
 * <p>{@link #READINESS_TIMEOUT}을 넘겨도 UP이다 — 풀이기 하나 때문에 배포를 세우지 않는다.
 */
@Slf4j
final class SolverWarmUp implements ApplicationListener<ApplicationReadyEvent>, HealthIndicator {

    static final Duration READINESS_TIMEOUT = Duration.ofMinutes(1);

    private final CpSatRosterSolver solver;
    private final boolean enabled;
    private final Clock clock;

    private volatile boolean settled;
    private volatile boolean failed;
    private volatile Instant readyAt;

    SolverWarmUp(CpSatRosterSolver solver, boolean enabled) {
        this(solver, enabled, Clock.systemUTC());
    }

    SolverWarmUp(CpSatRosterSolver solver, boolean enabled, Clock clock) {
        this.solver = solver;
        this.enabled = enabled;
        this.clock = clock;
        this.settled = !enabled;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        readyAt = clock.instant();
        if (!enabled) {
            log.info("roster solver warm-up disabled");
            return;
        }
        Thread.ofPlatform().name("roster-solver-warmup").daemon(true).start(this::warmUp);
    }

    void warmUp() {
        long started = System.nanoTime();
        try {
            solver.warmUp();
            log.info("roster solver warmed up in {} ms", (System.nanoTime() - started) / 1_000_000);
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            failed = true;
            log.error("roster solver is unavailable, roster runs will fail: {}", failure.toString(), failure);
        } finally {
            settled = true;
        }
    }

    @Override
    public Health health() {
        if (settled) {
            Health.Builder up = Health.up();
            return failed ? up.withDetail("solver", "DOWN").build() : up.build();
        }
        Instant since = readyAt;
        if (since != null && Duration.between(since, clock.instant()).compareTo(READINESS_TIMEOUT) > 0) {
            return Health.up().withDetail("warmUp", "timed out").build();
        }
        return Health.outOfService().withDetail("warmUp", "in progress").build();
    }
}
