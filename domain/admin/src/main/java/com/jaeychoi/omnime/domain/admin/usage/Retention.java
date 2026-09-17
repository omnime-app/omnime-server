package com.jaeychoi.omnime.domain.admin.usage;

import java.time.Instant;
import java.util.List;

/** 가입 주 코호트. {@code signupFrom}은 요청한 시작을 그 주 월요일(UTC)로 당긴 것이다. */
public record Retention(Instant signupFrom, Instant signupTo, List<RetentionCohort> cohorts) {}
