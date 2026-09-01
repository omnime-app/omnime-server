package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 변경·취소가 가리킬 수 있는 확정 일정 하나. {@code domain:schedule}의 타입을 그대로 쓰지 않는 이유는
 * 이 모듈이 그 모듈을 알지 못하기 때문이고, 판정에 필요한 것도 이 넷뿐이다.
 *
 * <p>{@code originPlatform}은 이 일정이 어느 출처에서 만들어졌는지다({@code slack} …). 손으로 만든
 * 일정에는 없다. 같은 출처에서 온 메시지가 같은 출처에서 온 일정을 가리킬 가능성이 높아 점수에 쓴다.
 */
public record ScheduleTargetCandidate(UUID scheduleId, String title, OffsetDateTime startAt, String originPlatform) {}
