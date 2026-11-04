package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;
import java.util.UUID;

/** 배정 표의 한 칸(사람 × 날). 사람은 근무 멤버 번호다. 칠하기는 이 칸 하나를 통째로 바꾼다. */
public record MemberDay(UUID memberId, LocalDate date) {}
