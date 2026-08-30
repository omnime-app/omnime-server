package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * AI가 해석한 일정 초안. 확정 일정({@code Schedule})과는 별도 타입이다.
 *
 * <p>모르는 값은 지어내지 않고 {@code null}로 둔다. {@code categoryId}는 AI가 사용자의 카테고리 목록을
 * 모르므로 항상 비어 있고, 사용자가 수락하면서 고른다.
 */
public record ScheduleDraft(
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        String location,
        String description,
        UUID categoryId,
        DraftRecurrence recurrence,
        OffsetDateTime recurrenceEndAt) {

    public ScheduleDraft {
        recurrence = recurrence == null ? DraftRecurrence.NONE : recurrence;
        // 반복하면서 하루를 넘겨 이어지는 일정은 둘 중 하나를 잘못 읽은 것이다. 지시문이 가르는 두
        // 모양 — 반복("매주 화요일")과 기간("9/5~9/6 워크샵") — 을 한 건이 동시에 가질 수 없다.
        // WEEKLY인데 종료가 사흘 뒤면 회차가 서로 겹쳐 달력에 계속 켜져 있는 막대로 그려진다.
        //
        // 버리는 쪽은 반복이다. 시작·종료 시각은 입력에 적혀 있어 사용자가 눈으로 확인할 수 있는
        // 사실이고, 반복은 낱말 하나에서 유추한 수식어다. 확인할 수 있는 쪽을 남긴다. 열거형 밖의
        // 반복 표기를 NONE으로 떨어뜨리는 것과 같은 판단이고, 사용자는 수락하면서 반복을 다시 붙일
        // 수 있다.
        //
        // 경계는 하루다. 종일 일정이 정확히 24시간짜리로 오는 일이 흔해서 그것까지 반복을 뺏으면
        // 멀쩡한 "매일 종일" 일정이 망가진다.
        if (recurrence != DraftRecurrence.NONE && spansMoreThanADay(startAt, endAt)) {
            recurrence = DraftRecurrence.NONE;
        }
        // 반복하지 않는 일정의 종료일과, 첫 회차보다 앞선 종료일은 버린다. 확정 일정은 후자를
        // 예외로 거부하므로(InvalidRecurrenceEndAtException) 그대로 두면 모델이 잘못 읽은 날짜
        // 하나가 수락 자체를 막는다. 초안 단계에서는 못 쓰는 값을 버리는 편이 낫다.
        if (recurrence == DraftRecurrence.NONE
                || (recurrenceEndAt != null && startAt != null && recurrenceEndAt.isBefore(startAt))) {
            recurrenceEndAt = null;
        }
    }

    /**
     * 제목과 시작 시각이 있어야 일정이다. 없는 것은 제안이 되지 못한다 — 판정을 이 타입에 두는 이유는
     * 모델이 여러 건을 돌려주면 그중 일부만 이 조건을 못 채울 수 있어서다. 그때 필요한 것은 해석 전체를
     * 실패시키는 예외가 아니라 못 쓰는 것 하나를 걸러 내는 술어다.
     */
    public boolean describesSchedule() {
        return title != null && !title.isBlank() && startAt != null;
    }

    private static boolean spansMoreThanADay(OffsetDateTime startAt, OffsetDateTime endAt) {
        return startAt != null
                && endAt != null
                && Duration.between(startAt, endAt).compareTo(Duration.ofDays(1)) > 0;
    }
}
