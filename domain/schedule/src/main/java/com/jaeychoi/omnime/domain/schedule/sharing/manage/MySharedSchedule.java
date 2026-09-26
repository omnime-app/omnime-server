package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 공유 관리의 한 줄.
 *
 * @param ownerName 공유한 사람의 닉네임(공유받은 쪽). 익명화된 사람이면 비어 있다
 */
public record MySharedSchedule(
        Schedule schedule, ScheduleRole myRole, String ownerName, int memberCount, int liveLinkCount) {}
