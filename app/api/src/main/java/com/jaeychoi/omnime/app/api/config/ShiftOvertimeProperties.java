package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 근무 종료 알림 정기 작업({@code schedule.shift-overtime-ask}, 연장 기획 Q1).
 *
 * @param lookback 실제 끝이 이만큼 안에 지난 근무만 묻는다. 서버가 오래 멈췄다 돌아와도 지난 근무 알림을 몰아 보내지 않는다
 * @param batchSize 한 번에 읽어 볼 근무 수. 한 회차는 이만큼씩 끝까지 훑는다
 */
@ConfigurationProperties(prefix = "schedule.shift-overtime-ask")
public record ShiftOvertimeProperties(Duration lookback, int batchSize) {

    public ShiftOvertimeProperties {
        if (lookback == null || lookback.isNegative() || lookback.isZero()) {
            throw new IllegalArgumentException("schedule.shift-overtime-ask.lookback must be positive");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("schedule.shift-overtime-ask.batch-size must be positive");
        }
    }
}
