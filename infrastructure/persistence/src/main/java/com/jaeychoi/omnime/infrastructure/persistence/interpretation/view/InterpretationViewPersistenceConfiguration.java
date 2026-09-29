package com.jaeychoi.omnime.infrastructure.persistence.interpretation.view;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewRepository;

/** 달력에 물은 말의 답을 남기는 어댑터를 배선한다. */
@Configuration
class InterpretationViewPersistenceConfiguration {

    @Bean
    CalendarViewRepository calendarViewRepository(InterpretationJobViewJpaRepository views) {
        return new JpaCalendarViewRepository(views);
    }
}
