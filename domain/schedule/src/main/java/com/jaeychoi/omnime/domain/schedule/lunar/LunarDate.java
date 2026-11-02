package com.jaeychoi.omnime.domain.schedule.lunar;

/**
 * 양력 날 하나가 떨어지는 음력 날.
 *
 * @param year 음력 해
 * @param month 음력 달(1~12)
 * @param day 음력 일(1~30)
 * @param leap 윤달인가
 */
public record LunarDate(int year, int month, int day, boolean leap) {}
