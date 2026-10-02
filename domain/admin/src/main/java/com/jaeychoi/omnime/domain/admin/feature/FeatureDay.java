package com.jaeychoi.omnime.domain.admin.feature;

import java.time.LocalDate;

/** UTC 하루에 그 항목을 한 사람 수와 건수. */
public record FeatureDay(LocalDate day, long users, long count) {}
