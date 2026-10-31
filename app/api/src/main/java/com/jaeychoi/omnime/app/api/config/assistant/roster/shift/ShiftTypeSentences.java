package com.jaeychoi.omnime.app.api.config.assistant.roster.shift;

import com.jaeychoi.omnime.domain.category.shift.InvalidShiftTypeException;

/**
 * 근무 시간대가 규칙을 어긴 까닭을 앱의 오류 문장 그대로({@code ApiExceptionHandler#handleInvalidShiftType}의 문장과 같다 — 한쪽만 바꾸지
 * 않는다). Omni가 카드를 만들기 전에 막을 때 모델이 그대로 옮긴다.
 */
final class ShiftTypeSentences {
    private ShiftTypeSentences() {}

    static String of(InvalidShiftTypeException invalid) {
        return switch (invalid.reason()) {
            case INVALID_TIME -> "근무 시간대의 시작과 끝을 다르게 정해 주세요.";
            case INVALID_BREAK -> "휴게 시간은 근무 시간보다 짧아야 해요.";
            case INVALID_NAME -> "근무 이름은 최대 20자까지 입력할 수 있어요.";
            case INVALID_CODE -> "근무 약칭은 최대 3자까지 입력할 수 있어요.";
            case INVALID_COLOR -> "근무 색을 다시 선택해 주세요.";
            case DUPLICATE_CODE -> "같은 근무 약칭이 이미 있어요.";
        };
    }
}
