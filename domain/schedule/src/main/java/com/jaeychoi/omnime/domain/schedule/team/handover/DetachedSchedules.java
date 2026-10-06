package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 모임을 떠난 사람의 일정을 정리한 결과.
 *
 * @param handedOver 넘긴 일정 → 새 관리자
 * @param deleted 참여자가 없어 지운 일정
 * @param left 멤버 줄·응답 줄·빠짐을 정리한 일정(이 사람이 주인이 아니던 것)
 */
public record DetachedSchedules(Map<UUID, UUID> handedOver, List<UUID> deleted, List<UUID> left) {

    public DetachedSchedules {
        handedOver = Map.copyOf(handedOver);
        deleted = List.copyOf(deleted);
        left = List.copyOf(left);
    }
}
