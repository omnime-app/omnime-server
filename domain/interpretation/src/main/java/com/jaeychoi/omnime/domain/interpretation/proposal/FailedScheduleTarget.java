package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

/**
 * 명령을 반영하지 못한 대상 하나.
 *
 * <p>{@code reason}은 <b>사용자에게 그대로 보여줄 한 줄</b>이다. 예외 이름이나 스택은 담지 않는다 —
 * 실패한 것은 사용자가 고른 일정이고, 화면에는 "이 일정만 안 됐어요"가 필요하지 우리 클래스 이름이
 * 필요한 것이 아니다.
 */
public record FailedScheduleTarget(UUID scheduleId, String reason) {}
