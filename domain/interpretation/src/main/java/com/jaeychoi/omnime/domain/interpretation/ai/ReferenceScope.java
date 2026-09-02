package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 변경·취소가 <b>몇 건을 가리키는지</b>. 무엇을 가리키는지가 아니라 몇 건인지만 말한다 —
 * 무엇인지는 {@link ScheduleReference}의 나머지 조건이 정한다.
 *
 * <p><b>{@link #ALL}과 검색어는 배타가 아니다.</b> "내일 회의 전부 취소해줘"는 {@code ALL}이면서
 * 검색어가 "회의"다. 내일 일정 전부가 아니라 내일 회의들 전부이고, 그래서 {@code ALL}에도 임베딩이
 * 필요하다.
 *
 * <p>모르는 값은 {@link #ONE}이다. 기울이는 방향이 안전한 쪽이어야 한다 — {@code ALL}로 잘못 읽으면
 * 여러 일정이 한꺼번에 바뀌거나 사라지지만, {@code ONE}으로 잘못 읽으면 한 건만 처리되고 나머지는
 * 사용자가 다시 말하면 된다.
 */
public enum ReferenceScope {

    /** 한 건을 가리킨다. 후보가 여럿이면 사용자가 고른다. */
    ONE,

    /** 조건에 맞는 전부를 가리킨다. 입력이 "전부·다·모두"라고 말했을 때만 나온다. */
    ALL;

    /**
     * 모델이 준 문자열을 읽는다. 열거형으로 직접 역직렬화하지 않는 이유는
     * {@link InterpretedSchedule}의 {@code action}과 같다 — 열거된 값 밖의 무언가 때문에 제목·시각까지
     * 멀쩡한 해석을 통째로 버릴 이유가 없다.
     */
    static ReferenceScope of(String value) {
        if (value == null) {
            return ONE;
        }
        try {
            return valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return ONE;
        }
    }
}
