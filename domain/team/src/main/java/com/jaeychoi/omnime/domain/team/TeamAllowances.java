package com.jaeychoi.omnime.domain.team;

import java.util.UUID;

/** 사람마다의 모임 한도. 요금제를 아는 {@code app:api}가 채운다. */
@FunctionalInterface
public interface TeamAllowances {

    TeamAllowance of(UUID userId);
}
