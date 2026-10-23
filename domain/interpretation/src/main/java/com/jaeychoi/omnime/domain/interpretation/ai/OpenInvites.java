package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 나에게 열린 모임 일정 참여 요청 — 기다리는 것과, 불참했지만 아직 시작 전인 것. AI 대화의 참여 답("토요일 러닝 갈게")이 이 중에서
 * 고른다. 진행 중인 모임이고 내가 아직 멤버인 것만, 시작이 이른 차례.
 */
@FunctionalInterface
public interface OpenInvites {

    OpenInvites NONE = userId -> List.of();

    List<Invite> of(UUID userId);

    /**
     * @param teamName 모임 이름. 그사이 이름을 모르면 빈 글
     * @param teamColor 모임 색(카드 꼬리표). 모르면 비어 있다
     */
    record Invite(
            UUID scheduleId,
            String title,
            OffsetDateTime startAt,
            boolean allDay,
            UUID teamId,
            String teamName,
            String teamColor) {}
}
