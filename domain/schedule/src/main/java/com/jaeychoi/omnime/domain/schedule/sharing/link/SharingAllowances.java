package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.util.UUID;

/** 소유자의 공유 상한. 요금제를 아는 {@code app:api}가 채운다. */
@FunctionalInterface
public interface SharingAllowances {

    SharingAllowance of(UUID ownerId);
}
