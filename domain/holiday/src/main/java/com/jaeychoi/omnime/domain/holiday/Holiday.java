package com.jaeychoi.omnime.domain.holiday;

import java.time.LocalDate;

/**
 * 공휴일 하루. 사용자가 만들지도 지우지도 못하는 불변 데이터라 {@code Schedule}과 같은 모델로 합치지
 * 않는다. 합치면 설날을 지울 수 있고, "다음주 일정 전부 취소"의 대상 후보가 되고, 외부 캘린더 동기화로
 * 나가 중복이 쌓이고, 지운 것을 다음 동기화가 되살린다. 타입을 가르면 그 넷이 저절로 막힌다.
 *
 * <p>{@code LocalDate}인 이유는 공휴일이 <b>날짜지 순간이 아니기</b> 때문이다. 시각과 타임존을 붙이면
 * 클라이언트마다 하루가 밀린다.
 */
public record Holiday(LocalDate date, String name, boolean substitute) {

    public Holiday {
        if (date == null) {
            throw new IllegalArgumentException("Holiday date must not be null");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Holiday name must not be blank");
        }
        name = name.strip();
    }
}
