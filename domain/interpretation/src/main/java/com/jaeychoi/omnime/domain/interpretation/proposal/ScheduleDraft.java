package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * AI가 해석한 일정 초안. 확정 일정({@code Schedule})과는 별도 타입이다.
 *
 * <p>모르는 값은 지어내지 않고 {@code null}로 둔다. {@code categoryId}는 AI가 사용자의 카테고리 목록을
 * 모르므로 항상 비어 있고, 사용자가 수락하면서 고른다.
 *
 * <p><b>{@code newDate}는 변경이 옮겨 갈 날짜다.</b> "9월 13일로 옮겨"처럼 날짜만 말한 변경에서 차고,
 * 그때 {@code startAt}은 비어 있다 — 시각은 바뀌지 않고 대상 일정의 것을 그대로 쓴다. 이 값이 초안에
 * 실려야 수락 시점에 무엇을 하려던 것인지 알 수 있다.
 */
public record ScheduleDraft(
        String title,
        OffsetDateTime startAt,
        LocalDate newDate,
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
     * 이 초안이 제안이 될 수 있는지. 판정을 이 타입에 두는 이유는 모델이 여러 건을 돌려주면 그중
     * 일부만 조건을 못 채울 수 있어서다 — 그때 필요한 것은 해석 전체를 실패시키는 예외가 아니라 못
     * 쓰는 것 하나를 걸러 내는 술어다.
     *
     * <p><b>기준은 조치마다 다르다.</b> 하나로 재면(제목 + 시작 시각) 날짜만 말한 변경과 취소가 전부
     * 버려진다. "내일 일정 다음주 화요일로 변경"에는 새 시각이 없고, "내일 회의 취소"에는 새 시각이
     * 있을 자리 자체가 없다.
     *
     * <ul>
     *   <li>{@code CREATE} — 제목과 시작 시각. 만들 일정의 시작을 모르면 만들 수 없다.
     *   <li>{@code UPDATE} — 제목과, 바꿀 것 하나. 새 시각({@code startAt})이든 새 날짜
     *       ({@code newDate})이든 실제로 얹히는 필드({@code endAt}·{@code location})든 하나는
     *       있어야 한다. <b>아무것도 안 바뀌는 변경은 제안이 될 수 없다.</b>
     *   <li>{@code CANCEL} — 제목만. 지우는 조치라 새 시각이 아예 없다.
     * </ul>
     */
    public boolean describesSchedule(ProposalType type) {
        if (title == null || title.isBlank()) {
            return false;
        }
        return switch (type == null ? ProposalType.CREATE : type) {
            case CREATE -> startAt != null;
            case UPDATE -> startAt != null || newDate != null || changesAField();
            case CANCEL -> true;
        };
    }

    /**
     * 시각 말고 실제로 대상에 얹히는 필드가 있는지. 목록이 {@code endAt}과 {@code location}뿐인 이유는
     * 반영하는 쪽이 그 둘만 옮기기 때문이다 — 제목과 설명은 변경에서 "기존 일정을 가리키는 이름"이라
     * 새 값으로 쓰지 않는다. 반영하지 않는 필드를 여기서 세면 아무것도 바뀌지 않는 제안이 통과한다.
     */
    private boolean changesAField() {
        return endAt != null || (location != null && !location.isBlank());
    }

    private static boolean spansMoreThanADay(OffsetDateTime startAt, OffsetDateTime endAt) {
        return startAt != null
                && endAt != null
                && Duration.between(startAt, endAt).compareTo(Duration.ofDays(1)) > 0;
    }
}
