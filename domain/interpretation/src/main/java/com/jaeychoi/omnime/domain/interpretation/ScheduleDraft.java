package com.jaeychoi.omnime.domain.interpretation;

import java.time.OffsetDateTime;

public record ScheduleDraft(
        String title, OffsetDateTime startAt, OffsetDateTime endAt, String location, double confidence) {}
