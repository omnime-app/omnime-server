package com.jaeychoi.omnime.domain.roster.solve;

import java.time.LocalDate;

/**
 * 그날 그 근무·포지션에 근무할 멤버로 채울 인원. 탈퇴한 멤버로 남은 지난 칸은 이미 뺐다.
 *
 * @param positionId 포지션 없는 근무 규칙이면 비어 있다
 */
public record SlotDemand(LocalDate date, String shiftId, String positionId, int count) {}
