package com.jaeychoi.omnime.domain.admin.home;

import java.time.Instant;

/**
 * UTC 정시 한 시간의 요청과 캘린더 등록. {@code requests}는 그 시간에 사용자가 보낸 요청 수(메신저 제외, 다시 보내기 제외),
 * {@code registrations}는 그 시간에 캘린더에 들어간 AI 제안 수다(정해진 시각 기준, 메신저 자동 포함). 둘 다 없는 시간은 빠진다.
 */
public record HourlyActivity(Instant hour, long requests, long registrations) {}
