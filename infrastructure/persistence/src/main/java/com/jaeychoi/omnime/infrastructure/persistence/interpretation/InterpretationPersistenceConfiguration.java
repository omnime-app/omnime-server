package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchorRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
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

    @Bean
    InterpretationJobRepository interpretationJobRepository(InterpretationJobJpaRepository jobs) {
        return new JpaInterpretationJobRepository(jobs);
    }

    @Bean
    RelevanceAnchorRepository relevanceAnchorRepository(RelevanceAnchorJpaRepository anchors) {
        return new JpaRelevanceAnchorRepository(anchors);
    }
}
