package com.jaeychoi.omnime.domain.interpretation.view;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 보기 답의 <b>"N개 더 보기"</b> — 그 답이 찾은 조건(기간·성격·이름·해냈는지)을 <b>다시 적용해</b> 맞은 것 전부를 페이지로 준다.
 *
 * <p>앱이 달력 목록 API로 열지 않는 이유는 둘이다. 달력 목록은 기간만 받아 "할 일만"·"치과만"·"남은 것만"을 걸 수 없어 대화의 목록과
 * 어긋나고, 받는 기간의 상한도 보기의 상한(1년)과 다르다. 그래서 "더 보기"는 언제나 이것 하나다(2026-09-28 결정).
 *
 * <p>찾는 길은 답을 낼 때와 같다({@link CalendarViewLookup}·{@link ViewConditions#matches}) — 저장한 기간은 답을 낼 때 실제로 찾은
 * 날짜다. 지금 값으로 다시 찾으므로 그 사이 넣거나 지운 일정도 반영된다. <b>번호는 싣지 않는다.</b> 번호는 대화에 보인 앞의 줄에만 있고
 * ("2번 4시로"가 가리키는 자리), 이 목록은 그 뒤까지 훑어보는 곳이다.
 *
 * <p>"다음 ~ 언제야"로 물은 답은 처음 맞는 하나뿐이라 여기서도 지금부터 처음 맞는 하나다.
 */
@RequiredArgsConstructor
public class ListViewMatches {

    /** 한 페이지의 줄 수. */
    public static final int PAGE_SIZE = 20;

    private final InterpretationJobRepository jobs;
    private final CalendarViewRepository views;
    private final CalendarViewLookup calendar;
    private final UserTimezoneResolver timezones;
    private final Clock clock;

    /**
     * @throws InterpretationJobNotFoundException 부른 사람의 요청이 아니거나, 달력에 물은 답이 없는 요청
     * @throws InvalidViewMatchCursorException 커서 모양이 틀렸다
     */
    public CursorPage<CalendarEntry> list(UUID userId, UUID requestId, String cursor) {
        ViewMatchCursor from = ViewMatchCursor.decode(cursor);
        jobs.findByIdAndUserId(requestId, userId).orElseThrow(() -> new InterpretationJobNotFoundException(requestId));
        CalendarViewAnswer answer = views.findByJobIds(List.of(requestId)).get(requestId);
        if (answer == null) {
            throw new InterpretationJobNotFoundException(requestId);
        }
        ViewConditions conditions = answer.conditions();
        ZoneId zone = timezones.timezoneOf(userId);
        // "다음 ~ 언제야"는 답을 낼 때처럼 지금부터 찾는다 — 오늘 0시부터 찾으면 오늘 이미 끝난 회차가 먼저 걸린다.
        OffsetDateTime searchFrom =
                conditions.next() ? OffsetDateTime.now(clock.withZone(zone)) : startOf(conditions.from(), zone);
        List<CalendarEntry> matched = calendar.within(userId, searchFrom, startOf(conditions.to(), zone)).stream()
                .filter(conditions.next() ? conditions::matchesNext : conditions::matches)
                .limit(conditions.next() ? 1 : Long.MAX_VALUE)
                .toList();
        int start = Math.min(from.offset(), matched.size());
        int end = Math.min(start + PAGE_SIZE, matched.size());
        boolean hasNext = end < matched.size();
        return new CursorPage<>(
                matched.subList(start, end), hasNext ? new ViewMatchCursor(end).encode() : null, hasNext);
    }

    private static OffsetDateTime startOf(LocalDate day, ZoneId zone) {
        return day.atStartOfDay(zone).toOffsetDateTime();
    }
}
