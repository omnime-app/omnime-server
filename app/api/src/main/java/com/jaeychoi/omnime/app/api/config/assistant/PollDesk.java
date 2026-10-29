package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollView;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ViewTimePoll;

import lombok.RequiredArgsConstructor;

/** 일정 조율 도구들이 함께 쓰는 창구 — 앱의 조율 화면과 같은 {@link ViewTimePoll}로 물어본 사람인지 보고, 후보 날짜와 칸을 푼다. */
@RequiredArgsConstructor
public final class PollDesk {
    private final ViewTimePoll viewTimePoll;
    private final UserTimezoneResolver timezones;

    /** 이 사람이 볼 수 있는(물어본 사람인) 조율. 아니면 비어 있다. */
    Optional<TimePollView> view(ToolContext context, UUID pollId) {
        UUID me = context.principal().userId();
        try {
            return Optional.of(viewTimePoll.view(me, pollId, timezones.timezoneOf(me)));
        } catch (TimePollNotFoundException hidden) {
            return Optional.empty();
        }
    }

    /** 이 사람이 볼 수 있는 조율 — 카드의 실행기가 그 사람의 id로 본다. 아니면 비어 있다. */
    Optional<TimePollView> viewAs(UUID userId, UUID pollId) {
        try {
            return Optional.of(viewTimePoll.view(userId, pollId, timezones.timezoneOf(userId)));
        } catch (TimePollNotFoundException hidden) {
            return Optional.empty();
        }
    }

    /** 참조를 남길 때의 확인 — 앱의 조율 화면을 열 수 있는 사람인가. */
    boolean visibleTo(UUID userId, UUID pollId) {
        try {
            viewTimePoll.view(userId, pollId, timezones.timezoneOf(userId));
            return true;
        } catch (TimePollNotFoundException hidden) {
            return false;
        }
    }

    ZoneId zoneOf(ToolContext context) {
        return timezones.timezoneOf(context.principal().userId());
    }

    static List<LocalDate> candidatesOf(TimePoll poll) {
        return poll.dateMode() == TimePollDateMode.DATES
                ? poll.dates()
                : poll.rangeStart().datesUntil(poll.rangeEnd().plusDays(1)).toList();
    }

    /** 칸 하나를 사람이 읽는 글로 — 시간대 투표는 그 사람 시간대의 시각, 하루 종일 투표는 날. */
    static String textOf(TimePollCell cell, ZoneId zone) {
        return cell.day() != null
                ? cell.day().toString()
                : cell.slotStart().atZone(zone).toLocalDateTime().toString();
    }
}
