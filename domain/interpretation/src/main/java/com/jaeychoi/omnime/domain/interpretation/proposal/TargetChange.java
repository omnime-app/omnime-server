package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

/** 찾을 때와 지금 시각이 다른 대상 하나. 앱은 "{이전} → {지금}으로 바뀌었어요"를 그린다. */
public record TargetChange(UUID scheduleId, TargetSnapshot before, TargetSnapshot now) {}
