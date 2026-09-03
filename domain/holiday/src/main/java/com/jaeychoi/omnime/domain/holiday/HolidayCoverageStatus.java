package com.jaeychoi.omnime.domain.holiday;

/**
 * 출처에 물어본 결과. {@link HolidayCoverage}와 나누어 두는 이유는 둘이 다른 것을 말하기 때문이다 —
 * 이쪽은 "출처에 물어봤더니 이랬다"는 기록이고, 저쪽은 "그래서 지금 답을 얼마나 믿을 수 있나"다.
 * 규칙표가 채우는 {@code PARTIAL}은 출처에 물어서 얻은 것이 아니므로 여기 값이 될 수 없다.
 */
public enum HolidayCoverageStatus {
    CONFIRMED,

    /**
     * 물었으나 출처가 그 해를 모른다고 했다. 호출 실패와 다르다 — 실패는 아무것도 적지 않고 다음
     * 회차가 다시 집는다.
     */
    UNAVAILABLE
}
