package com.jaeychoi.omnime.app.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.roster.RosterLimits;

/**
 * 근무표 설정({@code roster}).
 *
 * @param limits 근무표 하나의 크기 상한(S7)
 */
@ConfigurationProperties(prefix = "roster")
public record RosterProperties(Limits limits) {

    /**
     * @param maxMembers 근무할 멤버 수
     * @param maxMemberDays 근무할 멤버 수 × 기간 일수
     * @param maxPeriodDays 기간 일수
     */
    public record Limits(int maxMembers, int maxMemberDays, int maxPeriodDays) {}

    RosterLimits toLimits() {
        return new RosterLimits(limits.maxMembers(), limits.maxMemberDays(), limits.maxPeriodDays());
    }
}
