package com.jaeychoi.omnime.domain.schedule.sharing.link;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 링크를 연 사람이 참여하기 전에 보는 것.
 *
 * @param schedule 소유자의 일정. 메모(설명)는 응답에 싣지 않는다 — 참여한 뒤에 보인다
 * @param ownerName 공유한 사람의 닉네임. 익명화된 사람이면 비어 있다
 * @param myRole 이미 들어와 있으면 그 자리(소유자면 OWNER). 아니면 비어 있다
 * @param seatsUsed 함께하는 사람 수(소유자 제외)
 * @param seatsLimit 함께할 수 있는 사람 수. 다 찼어도 미리보기는 열린다 — 화면이 "다 찼어요"를 미리 보여 준다
 */
public record ShareLinkPreview(
        ShareLink link, Schedule schedule, String ownerName, ScheduleRole myRole, int seatsUsed, int seatsLimit) {}
