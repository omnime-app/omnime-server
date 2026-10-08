package com.jaeychoi.omnime.domain.admin.team;

import java.time.Instant;
import java.util.UUID;

/**
 * 숨기거나 푼 모임.
 *
 * @param name 모임 이름(평문) — 모임장에게 보내는 알림의 제목. 로그에 남기지 않는다
 * @param pendingDelete 삭제 대기 중이다 — 숨김을 풀어도 일정은 삭제 대기의 숨김 그대로 둔다
 */
public record HiddenTeam(UUID teamId, UUID ownerId, String name, boolean pendingDelete, Instant at) {}
