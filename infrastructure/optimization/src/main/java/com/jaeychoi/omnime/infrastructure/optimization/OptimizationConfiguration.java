package com.jaeychoi.omnime.infrastructure.optimization;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.roster.solve.RosterSolver;

/**
 * {@code domain:roster}의 풀이기 포트를 CP-SAT 어댑터로 배선한다. 어댑터는 포트 타입으로만 나간다 — 준비 확인({@link SolverWarmUp})이 같은
 * 것을 데운다.
 */
@Configuration
class OptimizationConfiguration {

    private final CpSatRosterSolver solver = new CpSatRosterSolver();

    @Bean
    RosterSolver rosterSolver() {
        return solver;
    }

    /**
     * 빈 이름이 헬스 지표 이름이다({@code solverWarmUp}) — readiness 그룹이 이 이름으로 넣는다. 시험은 {@code
     * roster.solver.warm-up-on-start=false}로 끈다.
     */
    @Bean
    SolverWarmUp solverWarmUp(@Value("${roster.solver.warm-up-on-start:true}") boolean warmUpOnStart) {
        return new SolverWarmUp(solver, warmUpOnStart);
    }
}
