package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 공유 목록의 한 줄(저장소가 돌려주는 모양). 제목 같은 잠긴 칸은 없다 — 일정은 따로 읽어 푼다.
 *
 * @param myRole 내 자리. 내가 공유한 쪽이면 OWNER
 * @param memberCount 함께하는 사람 수(소유자 제외)
 * @param liveLinkCount 켜진 링크 수. 공유받은 쪽에서는 0이다(보여 주지 않는다)
 */
public record SharedEntry(
        UUID scheduleId,
        UUID ownerId,
        OffsetDateTime startAt,
        ScheduleRole myRole,
        int memberCount,
        int liveLinkCount) {}
