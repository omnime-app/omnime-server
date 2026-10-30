package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.roster.RosterLimits;

/**
 * 근무표 설정({@code roster}).
 *
 * @param limits 근무표 하나의 크기 상한(S7)
 * @param requests 신청 받기 정기 작업(마감 하루 전·마감)
 */
@ConfigurationProperties(prefix = "roster")
public record RosterProperties(Limits limits, Requests requests) {

    /**
     * @param maxMembers 근무할 멤버 수
     * @param maxMemberDays 근무할 멤버 수 × 기간 일수
     * @param maxPeriodDays 기간 일수
     */
    public record Limits(int maxMembers, int maxMemberDays, int maxPeriodDays) {}

    /**
     * @param interval 정기 작업 회차 사이
     * @param batchSize 한 번에 읽어 볼 근무표 수
     */
    public record Requests(Duration interval, int batchSize) {}

    RosterLimits toLimits() {
        return new RosterLimits(limits.maxMembers(), limits.maxMemberDays(), limits.maxPeriodDays());
    }
}
