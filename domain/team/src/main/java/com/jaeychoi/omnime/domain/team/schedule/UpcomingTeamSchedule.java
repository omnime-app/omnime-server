package com.jaeychoi.omnime.domain.team.schedule;

import java.time.Instant;
import java.util.UUID;

/** 모임의 앞으로 일정 하나 — 모임 삭제를 막을 때 화면에 보여 준다. 만든 사람의 이름은 {@code app:api}가 붙인다. */
public record UpcomingTeamSchedule(UUID scheduleId, String title, Instant startAt, UUID creatorId) {}
