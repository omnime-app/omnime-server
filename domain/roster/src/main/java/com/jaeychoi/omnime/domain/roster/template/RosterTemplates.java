package com.jaeychoi.omnime.domain.roster.template;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 근무 규칙 저장소. 지운 것(소프트 삭제)은 어디에서도 보이지 않는다. */
public interface RosterTemplates {

    void insert(RosterTemplate template);

    /** 그 모임의 근무 규칙. 다른 모임의 것이면 없는 것과 같다. */
    Optional<RosterTemplate> find(UUID teamId, UUID templateId);

    /** 만든 차례. */
    List<RosterTemplate> listByTeam(UUID teamId);

    /** 이름·규칙·고친 시각을 바꾼다. @return 바꿨으면 참. 없거나 지웠으면 거짓 */
    boolean update(RosterTemplate template);

    /** @return 지웠으면 참. 없거나 이미 지웠으면 거짓 */
    boolean softDelete(UUID teamId, UUID templateId, Instant now);
}
