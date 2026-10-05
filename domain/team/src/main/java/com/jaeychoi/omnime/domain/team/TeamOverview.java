package com.jaeychoi.omnime.domain.team;

import java.util.UUID;

/**
 * 멤버가 아닌 사람에게 보여 주는 모임 한 장 — 모임과 모임장, 멤버 수. 여러 모임을 한 번에 읽을 때 쓴다({@link Teams#overviewsOf}).
 *
 * @param ownerId 모임장. 이름·사진은 {@code app:api}가 붙인다
 * @param memberCount 멤버 줄 수(모임장 포함). 가입 신청은 세지 않는다
 */
public record TeamOverview(Team team, UUID ownerId, int memberCount) {}
