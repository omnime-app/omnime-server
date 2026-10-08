package com.jaeychoi.omnime.domain.admin.team;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/** 운영 콘솔의 모임 — 숨긴 모임까지 본다(앱 쪽 저장소는 숨긴 모임을 없는 것으로 본다). */
public interface AdminTeamRepository {

    /**
     * 모임 목록, 최근에 만든 차례. 이름으로는 찾지 않는다 — 원문이라서다.
     *
     * @param teamId 이 모임만. 비어 있으면 조건 없음
     * @param ownerId 이 사람이 모임장인 모임만. 비어 있으면 조건 없음
     * @param hiddenOnly 숨긴 모임만
     */
    PageResult<AdminTeamSummary> find(UUID teamId, UUID ownerId, boolean hiddenOnly, Instant now, PageRequest page);

    Optional<AdminTeamDetail> detail(UUID teamId, Instant now);

    Optional<AdminTeamOriginal> original(UUID teamId);

    /** 숨긴다. 이미 숨겼거나 없으면 비어 있다 — 한 번만 숨기고 한 번만 알린다. */
    Optional<HiddenTeam> hide(UUID teamId, Instant at);

    /** 숨김을 푼다. 숨기지 않았거나 없으면 비어 있다. */
    Optional<HiddenTeam> unhide(UUID teamId, Instant at);

    boolean exists(UUID teamId);
}
