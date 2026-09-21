package com.jaeychoi.omnime.domain.schedule.port;

import java.util.Set;
import java.util.UUID;

/**
 * 마감이 있는 종류. 그 종류로 지정한 일정만 <b>밀릴 수 있다</b>.
 *
 * <p>{@code domain:schedule}은 종류의 성격을 알지 못하므로 포트로 둔다 — 어떤 성격이 마감을 쓰는지는
 * {@code app:api}가 정한다. {@code ScheduleCategoryOwnership}과 같은 꼴이다.
 */
public interface DeadlineCategories {

    /** 비어 있으면 그 사람에게 밀릴 수 있는 일정이 하나도 없다는 뜻이다. */
    Set<UUID> idsFor(UUID userId);
}
