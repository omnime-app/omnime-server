package com.jaeychoi.omnime.domain.holiday;

/**
 * 공휴일이 통하는 나라. 지금 값은 {@link #KR} 하나뿐이고 다국가는 범위 밖이다.
 *
 * <p>값이 하나인데도 타입으로 두는 이유는 나중이 아니라 지금 때문이다 — 저장소의 키가 나라를 포함해야
 * 두 번째 나라를 붙일 때 스키마 마이그레이션이 필요 없고, 그 키를 문자열 상수로 흘리면 어디선가
 * {@code "kr"}로 적힌다.
 */
public enum HolidayCountry {
    KR
}
