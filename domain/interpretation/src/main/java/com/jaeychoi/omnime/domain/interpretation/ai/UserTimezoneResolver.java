package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.ZoneId;
import java.util.UUID;

/**
 * 해석을 요청한 사용자의 시간대. 지시문의 기준 시각을 이 시간대에서 만든다 — 서버 기본 시간대로
 * 대신하면 "다음 주 화요일"이 사용자가 아닌 서버 달력에서 풀린다.
 *
 * <p>시간대는 {@code domain:user}가 들고 있고 {@code domain:interpretation}은 그 모듈을 알지 못한다.
 * 엮는 일은 {@code app:api}가 한다.
 */
public interface UserTimezoneResolver {

    ZoneId timezoneOf(UUID userId);
}
