package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.interpretation.ai.RecentScheduleLookup;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchorRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.QuotaResetRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

/** {@code domain:interpretation}이 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class InterpretationPersistenceConfiguration {

    @Bean
    ScheduleProposalRepository scheduleProposalRepository(
            ScheduleProposalJpaRepository proposals,
            InterpretationAssetJpaRepository sourceAssets,
            InterpretationTargetCandidateJpaRepository targetCandidates,
            InterpretationTargetJpaRepository targets) {
        return new JpaScheduleProposalRepository(proposals, sourceAssets, targetCandidates, targets);
    }

    /**
     * 한도를 세는 것과 잡을 남기는 것을 한 트랜잭션에 묶어야 해서 {@link TransactionTemplate}를 받는다.
     * 어댑터가 {@code final}이라 {@code @Transactional} 프록시를 쓸 수 없다.
     */
    @Bean
    InterpretationJobRepository interpretationJobRepository(
            InterpretationJobJpaRepository jobs,
            InterpretationJobMessageJpaRepository messages,
            TransactionTemplate transactionTemplate) {
        return new JpaInterpretationJobRepository(jobs, messages, transactionTemplate);
    }

    @Bean
    RelevanceAnchorRepository relevanceAnchorRepository(RelevanceAnchorJpaRepository anchors) {
        return new JpaRelevanceAnchorRepository(anchors);
    }

    @Bean
    RecentScheduleLookup recentScheduleLookup(JdbcTemplate jdbc) {
        return new JdbcRecentScheduleLookup(jdbc);
    }

    @Bean
    QuotaResetRepository quotaResetRepository(JdbcTemplate jdbc) {
        return new JdbcQuotaResetRepository(jdbc);
    }
}
