package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 점검 모드 설정. {@code enabled}가 켜져 있는 동안 API는 아무 일도 하지 않고 503을 돌려준다.
 *
 * <p>{@code message}는 클라이언트가 그대로 화면에 띄우는 문구라 사용자가 읽을 수 있는 한국어여야
 * 한다. 이유와 예상 종료 시각이 점검마다 다르므로 운영이 배포 없이 바꿀 수 있게 설정으로 뺀다.
 *
 * <p>{@code retryAfter}는 {@code Retry-After} 헤더에 초 단위로 실린다.
 */
@ConfigurationProperties(prefix = "maintenance")
public record MaintenanceProperties(boolean enabled, String message, Duration retryAfter) {}
