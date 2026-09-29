package com.jaeychoi.omnime.infrastructure.persistence.interpretation.earlier;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversationRepository;

/** 대화 요청마다 모델이 본 앞 턴의 번호 표를 남기는 어댑터를 배선한다. */
@Configuration
class InterpretationEarlierPersistenceConfiguration {

    @Bean
    EarlierConversationRepository earlierConversationRepository(InterpretationJobEarlierJpaRepository earlier) {
        return new JpaEarlierConversationRepository(earlier);
    }
}
