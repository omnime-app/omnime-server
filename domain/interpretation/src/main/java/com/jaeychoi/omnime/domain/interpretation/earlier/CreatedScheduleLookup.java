package com.jaeychoi.omnime.domain.interpretation.earlier;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * 수락한 새 일정 제안이 <b>무엇이 되었는지</b> — 제안 id → 만든 일정 id. 제안은 자기가 무엇이 되었는지 모르고 링크는 일정 쪽에만
 * 있어서, 두 도메인을 함께 아는 {@code app:api}가 구현한다. 아직 수락하지 않았거나 만든 일정이 지워졌으면 키가 없다.
 */
public interface CreatedScheduleLookup {

    Map<UUID, UUID> createdFrom(UUID userId, Collection<UUID> proposalIds);
}
