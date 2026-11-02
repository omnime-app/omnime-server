package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.List;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftLunar;

/**
 * 생성이 만들려는 <b>새 일정</b>. 변경·취소에는 없다.
 *
 * <p>생성만 따로 담는 이유는 같은 이름이 조치마다 다른 것을 뜻하기 때문이다 — 여기 {@code title}은
 * 새로 만들 일정의 이름이지만, 변경·취소의 이름은 <b>기존 일정을 가리키는 말</b>이라
 * {@link ScheduleReference#query()}에 있다. 한 칸에 두면 "주간 팀 회의"가 모델이 줄여 부른 "회의"로
 * 덮인다.
 *
 * <p>{@code recurrence}와 {@code kind}를 열거형이 아니라 문자열로 받는 이유는
 * {@link InterpretedSchedule}의 {@code action}과 같다 — 열거된 값 밖의 무언가가 오면 Jackson이
 * 역직렬화에서 죽고, 낱말 하나 때문에 나머지가 멀쩡한 해석을 통째로 버리게 된다.
 *
 * <p>{@code recurrenceWeekdays}는 1=월..7=일이다. 값을 믿지 않고 {@code ScheduleDraft}가 다듬는다 —
 * 범위 밖의 수와 WEEKLY가 아닌 주기에 붙은 목록은 거기서 버려진다.
 */
public record InterpretedNewSchedule(
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        Boolean allDay,
        String location,
        String description,
        String kind,
        String recurrence,
        List<Integer> recurrenceWeekdays,
        OffsetDateTime recurrenceEndAt,
        Integer anniversarySinceYear,
        /** 입력이 이미 나눠 둔 조각. 할 일(TODO)일 때만 온다. */
        List<String> steps,
        /** 여정의 코스. 여정(ITINERARY)일 때만 오고, 읽는 쪽이 상한에서 잘라 둔다. */
        List<InterpretedCourseStop> courseStops,
        /** 모델이 상한보다 많은 곳을 말해 읽는 쪽이 잘랐는지. */
        Boolean courseTruncated,
        /** 모임 조각의 답. AI 대화에서 {@code @}으로 모임을 고른 새 일정에만 있고, 그 밖에는 비어 있다. */
        InterpretedTeamAsk team,
        /** 사람이 음력으로 말한 날. 시작은 이미 그 날의 양력이다. 음력이 아니면 비어 있다. */
        DraftLunar lunar) {

    public List<String> stepsOrEmpty() {
        return steps == null ? List.of() : steps;
    }

    DraftCourse course() {
        if (courseStops == null || courseStops.isEmpty()) {
            return DraftCourse.none();
        }
        return new DraftCourse(
                courseStops.stream()
                        .filter(java.util.Objects::nonNull)
                        .map(InterpretedCourseStop::toDraft)
                        .toList(),
                Boolean.TRUE.equals(courseTruncated));
    }
}
