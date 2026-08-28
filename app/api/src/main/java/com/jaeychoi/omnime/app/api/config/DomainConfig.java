package com.jaeychoi.omnime.app.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.interpretation.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ScheduleInterpretationService;

@Configuration
public class DomainConfig {

    @Bean
    ScheduleInterpretationService scheduleInterpretationService(AiGateway aiGateway) {
        return new ScheduleInterpretationService(aiGateway);
    }
}
