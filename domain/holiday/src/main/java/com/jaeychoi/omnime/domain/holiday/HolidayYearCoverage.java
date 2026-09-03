package com.jaeychoi.omnime.domain.holiday;

import java.time.Instant;

/**
 * 그 해를 언제 물어봤고 답이 무엇이었나.
 *
 * <p>{@code askedAt}이 있어야 <b>과거의 모름과 미래의 모름을 다르게 다룰 수 있다.</b> KASI는 해가
 * 갈수록 앞을 늘려서 지금 2028년까지 알고 2029년은 모른다. 미래의 {@code UNAVAILABLE}은 언젠가
 * 뒤집히므로 다시 물어야 하고, 2003년 이하의 {@code UNAVAILABLE}은 뒤집힐 일이 없다.
 */
public record HolidayYearCoverage(int year, HolidayCoverageStatus status, Instant askedAt) {}
