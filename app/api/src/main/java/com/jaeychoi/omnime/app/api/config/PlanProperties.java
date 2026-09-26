package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.billing.PlanCatalog;
import com.jaeychoi.omnime.domain.billing.PlanId;
import com.jaeychoi.omnime.domain.billing.PlanLimits;

/**
 * 요금제마다의 상한({@code application-plan.yml}). 값이 곧 요금제라 설정으로 둔다.
 *
 * <p>요금제 이름을 키로 받는 대신 요금제마다 칸을 둔다 — 키가 열려 있으면 오타 난 요금제가 조용히 무시된다.
 */
@ConfigurationProperties(prefix = "plans")
public record PlanProperties(Limits free, Limits plus) {

    public record Limits(
            int monthlyInterpretations,
            int maxIntegrations,
            int maxRoomsPerIntegration,
            int voiceSeconds,
            int voiceCharacters,
            int maxCategories,
            int maxStepsPerSchedule,
            boolean adFree,
            Duration calendarImportInterval,
            Duration integrationPollInterval,
            int maxSharedSchedules,
            int maxMembersPerSchedule,
            List<Duration> shareDurations,
            int maxActiveSharePerSchedule) {

        PlanLimits toDomain() {
            return new PlanLimits(
                    monthlyInterpretations,
                    maxIntegrations,
                    maxRoomsPerIntegration,
                    voiceSeconds,
                    voiceCharacters,
                    maxCategories,
                    maxStepsPerSchedule,
                    adFree,
                    calendarImportInterval,
                    integrationPollInterval,
                    new PlanLimits.Sharing(
                            maxSharedSchedules, maxMembersPerSchedule, shareDurations, maxActiveSharePerSchedule));
        }
    }

    PlanCatalog toCatalog() {
        return new PlanCatalog(Map.of(PlanId.FREE, free.toDomain(), PlanId.PLUS, plus.toDomain()));
    }
}
