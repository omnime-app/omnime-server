package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;

/**
 * 시간 투표 만들기 입력(설계 6절 {@code POST /v1/teams/{teamId}/time-polls}).
 *
 * @param audience 누구에게. 비우면 멤버 모두
 * @param targetUserIds 고른 멤버. {@link TeamAudience#SELECTED}일 때만 본다. 만든 사람은 늘 든다
 * @param applyOpen 신청 받기. 비우면 받는다. 멤버 모두면 늘 받는다
 * @param dates 날짜 선택({@link TimePollDateMode#DATES})일 때 고른 날
 * @param rangeStart 기간 선택({@link TimePollDateMode#RANGE})일 때 첫날
 * @param rangeEnd 기간 선택일 때 끝날(그날 포함)
 * @param windowStart 시간대 투표의 가능한 시간 시작(30분 경계)
 * @param windowEnd 시간대 투표의 가능한 시간 끝(30분 경계). 00:00은 그날 자정(24:00)이다
 * @param durationMinutes 시간대 투표의 소요 시간(30분 단위)
 * @param durationDays 하루 종일 투표의 소요 일수
 * @param deadlineAt 응답 마감. 비우면 첫 날짜 전날 21:00(투표 시간대)
 * @param timezone 날짜·시각을 읽는 기준 — 만든 사람의 시간대
 * @param creatorAnswer 만든 사람의 답. 반드시 있어야 한다(화면: 보내기 전에 먼저 칠한다)
 * @param replacesPollId 다른 날짜로 다시 물을 때 갈음할 옛 투표. 같은 모임·내가 만든·모으는 중이거나 마감한 것이어야 하고, 새 투표를
 *     만드는 트랜잭션에서 알림 없이 닫힌다. 비우면 새로 묻는다
 */
public record NewTimePoll(
        String title,
        TeamCategoryType categoryType,
        TeamAudience audience,
        List<UUID> targetUserIds,
        Boolean applyOpen,
        TimePollUnit unit,
        TimePollDateMode dateMode,
        List<LocalDate> dates,
        LocalDate rangeStart,
        LocalDate rangeEnd,
        LocalTime windowStart,
        LocalTime windowEnd,
        Integer durationMinutes,
        Integer durationDays,
        Instant deadlineAt,
        String timezone,
        String location,
        String notes,
        List<Integer> reminderMinutesBeforeList,
        TimePollReply creatorAnswer,
        UUID replacesPollId) {

    public NewTimePoll {
        audience = audience == null ? TeamAudience.ALL : audience;
        targetUserIds = targetUserIds == null ? List.of() : List.copyOf(targetUserIds);
        dates = dates == null ? List.of() : List.copyOf(dates);
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(reminderMinutesBeforeList);
    }
}
