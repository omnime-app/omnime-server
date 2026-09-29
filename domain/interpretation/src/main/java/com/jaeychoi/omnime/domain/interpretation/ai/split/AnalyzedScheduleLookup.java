package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.util.Optional;
import java.util.UUID;

/**
 * 분석할 일정을 읽는다. 일정·종류·하위 작업·요금제는 이 모듈이 모르는 것이라 포트로 두고 {@code app:api}가 채운다.
 *
 * <p><b>이 사람이 지금 고칠 수 있는 일정일 때만</b> 준다 — 소유자이거나 함께 편집하는 사람. 없는 일정·지운 일정·보기만
 * 가능한 일정·가져온 일정(원본이 이긴다)은 빈 값이다. 요청과 워커 사이에 일정이 지워졌거나 자리를 잃었으면 모델을 부르지
 * 않고 끝내는 근거가 된다.
 */
public interface AnalyzedScheduleLookup {

    Optional<AnalyzedSchedule> find(UUID userId, UUID scheduleId);
}
