package com.jaeychoi.omnime.domain.schedule.overtime;

import java.util.UUID;

/**
 * 근무 하나에서 지운 연장 줄 하나 — 누가 남겼고 얼마였나. 알림 문구("남긴 연장 2시간을 삭제했어요")의 재료다.
 *
 * @param userId 남긴 사람
 * @param minutes 남긴 길이(분)
 */
public record RemovedShiftOvertime(UUID userId, int minutes) {}
