package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Instant;
import java.util.UUID;

/** 함께 보는 값을 마지막으로 바꾼 사람과 때. */
public record LastEdit(UUID userId, Instant at) {}
