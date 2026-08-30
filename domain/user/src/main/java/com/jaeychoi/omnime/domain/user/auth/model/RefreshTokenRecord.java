package com.jaeychoi.omnime.domain.user.auth.model;

import java.util.UUID;

/**
 * 저장소에 남아 있는 리프레시 토큰의 상태.
 *
 * <p>{@code familyId}는 한 번의 로그인에서 파생된 회전 계열을 묶는다. 재사용이 감지되면 계열
 * 전체를 폐기한다.
 */
public record RefreshTokenRecord(String value, UUID userId, UUID familyId, boolean used) {}
