package com.jaeychoi.omnime.domain.holiday;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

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

    /**
     * 같은 날짜의 여러 건을 <b>한 줄로 합친다.</b> 출처는 한 날짜를 여러 줄로 주지만 달력이 그리는
     * 것은 하루 한 칸이다 — 2025년 5월 5일은 어린이날이면서 부처님오신날이었다.
     *
     * <p>합치는 자리를 표가 아니라 여기 두는 이유는, <b>표의 유니크 키에 이름을 넣으면 같은 공휴일을
     * 다르게 부르는 것까지 다른 행이 되기 때문이다.</b> 시드가 '3·1절'로 넣은 날에 출처가 '삼일절'을
     * 주면서 실제로 행이 두 벌 남았고 달력에 빨간 점이 두 개 찍혔다.
     *
     * <p><b>대체공휴일 표시는 전부가 대체일 때만 남는다.</b> 이 값은 "이 날이 쉬는 이유가 대체뿐인가"를
     * 뜻하므로, 원래 공휴일이 하나라도 끼어 있으면 그 날은 대체일이 아니다.
     */
    public static Holiday merged(List<Holiday> sameDate) {
        Holiday first = sameDate.getFirst();
        if (sameDate.size() == 1) {
            return first;
        }
        String name = sameDate.stream().map(Holiday::name).distinct().collect(Collectors.joining(NAME_SEPARATOR));
        return new Holiday(first.date(), name, sameDate.stream().allMatch(Holiday::substitute));
    }

    /** 화면에 그대로 나가는 문자열이라 쉼표 뒤에 공백을 둔다. */
    private static final String NAME_SEPARATOR = ", ";
}
