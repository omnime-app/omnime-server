package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.billing.PlanCatalog;
import com.jaeychoi.omnime.domain.billing.PlanId;
import com.jaeychoi.omnime.domain.billing.PlanLimits;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;

/**
 * 요금제마다의 상한({@code application-plan.yml}). 값이 곧 요금제라 설정으로 둔다.
 *
 * <p>요금제 이름을 키로 받는 대신 요금제마다 칸을 둔다 — 키가 열려 있으면 오타 난 요금제가 조용히 무시된다.
 *
 * @param roster 근무표 하나의 크기 상한(S7). 상한 값은 모두 이 파일에 둔다 — 지금은 요금제마다 다르지 않아 한 벌이다
 * @param shift 개인 근무 여러 날 만들기의 날 수 상한. 요금제마다 다르지 않아 한 벌이다
 */
@ConfigurationProperties(prefix = "plans")
public record PlanProperties(Limits free, Limits plus, Roster roster, Shift shift) {

    /** @param maxDaysPerBatch 근무 여러 날 만들기 한 번에 담는 날 수(개인 근무 서버 설계 4절) */
    public record Shift(int maxDaysPerBatch) {

        ShiftBatchLimit toDomain() {
            return new ShiftBatchLimit(maxDaysPerBatch);
        }
    }

    /**
     * @param maxMembers 근무표 하나의 근무할 멤버 수
     * @param maxMemberDays 근무할 멤버 수 × 기간 일수
     * @param maxPeriodDays 기간 일수
     */
    public record Roster(int maxMembers, int maxMemberDays, int maxPeriodDays) {

        RosterLimits toDomain() {
            return new RosterLimits(maxMembers, maxMemberDays, maxPeriodDays);
        }
    }

    public record Limits(
            int monthlyInterpretations,
            int maxIntegrations,
            int maxRoomsPerIntegration,
            int voiceSeconds,
            int voiceCharacters,
            int maxCategories,
            int maxStepsPerSchedule,
            int maxNotesLength,
            int maxMemos,
            int maxMemoLength,
            int maxInterpretationTextLength,
            boolean adFree,
            Duration calendarImportInterval,
            Duration integrationPollInterval,
            int maxSharedSchedules,
            int maxMembersPerSchedule,
            List<Duration> shareDurations,
            int maxActiveSharePerSchedule,
            List<ScheduleRole> shareRoles,
            boolean shareHideFields,
            boolean shareUntilRevoked,
            int maxTeams,
            int maxMembersPerTeam,
            int monthlyAiBudgetKrw) {

        /** 자리 이름은 여기서 열거로 받는다 — 오타 난 자리가 기동에서 드러난다. 소유자 자리는 내어 줄 수 없다. */
        public Limits {
            if (shareRoles != null && shareRoles.contains(ScheduleRole.OWNER)) {
                throw new IllegalArgumentException("share-roles cannot hand out the owner's place");
            }
        }

        PlanLimits toDomain() {
            return new PlanLimits(
                    monthlyInterpretations,
                    maxIntegrations,
                    maxRoomsPerIntegration,
                    voiceSeconds,
                    voiceCharacters,
                    maxCategories,
                    maxStepsPerSchedule,
                    maxNotesLength,
                    maxMemos,
                    maxMemoLength,
                    maxInterpretationTextLength,
                    adFree,
                    calendarImportInterval,
                    integrationPollInterval,
                    new PlanLimits.Sharing(
                            maxSharedSchedules,
                            maxMembersPerSchedule,
                            shareDurations,
                            maxActiveSharePerSchedule,
                            shareRoles == null
                                    ? null
                                    : shareRoles.stream().map(Enum::name).toList(),
                            shareHideFields,
                            shareUntilRevoked),
                    maxTeams,
                    maxMembersPerTeam);
        }
    }

    /**
     * 그 요금제의 한 달 AI 비용 예산(원). 앱에 내려가는 한도({@code PlanLimits})에 넣지 않는다 — 사용자가 보는 약속이
     * 아니라 비용이 순매출의 13%를 넘지 않게 서버가 스스로 거는 상한이다.
     */
    int monthlyAiBudgetKrw(PlanId plan) {
        return plan == PlanId.PLUS ? plus.monthlyAiBudgetKrw() : free.monthlyAiBudgetKrw();
    }

    PlanCatalog toCatalog() {
        return new PlanCatalog(Map.of(PlanId.FREE, free.toDomain(), PlanId.PLUS, plus.toDomain()));
    }
}
