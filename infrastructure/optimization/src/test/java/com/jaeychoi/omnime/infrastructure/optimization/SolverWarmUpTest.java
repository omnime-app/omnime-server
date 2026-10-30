package com.jaeychoi.omnime.infrastructure.optimization;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;

/** 준비 확인 — 데우기 전에는 readiness를 붙잡고, 데우면 UP이다. 끄면 처음부터 UP이다. */
class SolverWarmUpTest {

    @Test
    void holdsReadinessUntilTheSolverIsWarm() {
        CpSatRosterSolver solver = new CpSatRosterSolver();
        SolverWarmUp warmUp = new SolverWarmUp(solver, true);
        assertThat(warmUp.health().getStatus()).isEqualTo(Status.OUT_OF_SERVICE);

        warmUp.warmUp();

        assertThat(warmUp.health().getStatus()).isEqualTo(Status.UP);
        assertThat(warmUp.health().getDetails()).doesNotContainKey("solver");
        assertThat(solver.available()).isTrue();
    }

    @Test
    void isReadyAtOnceWhenDisabled() {
        assertThat(new SolverWarmUp(new CpSatRosterSolver(), false).health().getStatus())
                .isEqualTo(Status.UP);
    }
}
