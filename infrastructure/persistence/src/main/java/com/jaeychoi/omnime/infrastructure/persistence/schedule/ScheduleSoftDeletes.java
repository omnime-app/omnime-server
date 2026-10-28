package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;

/** 일정의 지움 표시. 저장소 조각이라 부르는 쪽의 트랜잭션에서 돈다. 문장은 {@link ScheduleDeletionSql}이 든다. */
interface ScheduleSoftDeletes {

    /**
     * @param ownerId 그 사람의 일정만. 비어 있으면 id로만 고른다
     * @return 새로 지운 수
     */
    int softDelete(UUID ownerId, Collection<UUID> ids, ScheduleDeletion deletion);

    /** {@link ScheduleDeletionSql#reviveDevicePaired}. */
    List<UUID> reviveDevicePaired(UUID ownerId, String provider, Collection<String> eventIds);

    /** {@link ScheduleDeletionSql#reviveImported}. */
    Optional<UUID> reviveImported(UUID ownerId, String platform, String externalId);
}
