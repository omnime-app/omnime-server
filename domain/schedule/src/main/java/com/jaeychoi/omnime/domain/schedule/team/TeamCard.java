package com.jaeychoi.omnime.domain.schedule.team;

import java.util.UUID;

/** 모임 일정 응답에 싣는 모임의 이름(풀어 둔 글)과 색. 모임 일정의 색은 모임 색이다. */
public record TeamCard(UUID teamId, String name, String color) {}
