package com.jaeychoi.omnime.domain.schedule.overtime;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 근무표가 근무를 지워(다시 게시·근무 바꾸기·근무표에서 빠짐·근무표 지우기) 함께 지운 연장 하나. 남긴 사람에게 "11월 3일 근무가 바뀌어 남긴
 * 연장 2시간을 삭제했어요." 한 통이 간다.
 *
 * @param userId 연장을 남긴 사람(= 그 근무에 배정됐던 멤버)
 * @param scheduleId 지운 근무 일정
 * @param teamId 그 근무의 모임 — 알림 제목(모임 이름)
 * @param day 근무 날 — 근무 시작을 근무 일정의 시간대(= 근무표 시간대)로 읽은 날
 * @param minutes 지운 연장 길이(분)
 */
public record DroppedShiftOvertime(UUID userId, UUID scheduleId, UUID teamId, LocalDate day, int minutes) {}
