package com.jaeychoi.omnime.domain.interpretation.view;

/**
 * 답의 한 줄을 지금 모습으로 그린 것. {@code number}는 답에 남긴 차례(1부터)라 앞의 줄이 사라져도 바뀌지 않는다.
 */
public record NumberedEntry(int number, CalendarEntry entry) {}
