package com.jaeychoi.omnime.domain.schedule.team.list;

import java.util.List;

/**
 * 모임 화면 일정 칸의 한 페이지({@link ListTeamSchedules#list}).
 *
 * @param dismissedCount 이 사람이 이 모임에서 관심 없음으로 둔 <b>예정</b> 일정 수 — 아직 끝나지 않았고(예정 갈래와 같은 판정, 기준
 *     시각은 첫 페이지의 것) 지금 자리가 {@link com.jaeychoi.omnime.domain.schedule.team.MyPlace#CAN_APPLY}인 것만. 지난 일정은
 *     세지 않는다. 페이지와 갈래({@code scope})에 상관없이 같은 값이다 — 앱의 "관심 없는 일정 N개"
 */
public record TeamSchedulePage(List<TeamScheduleRow> content, String nextCursor, boolean hasNext, int dismissedCount) {}
