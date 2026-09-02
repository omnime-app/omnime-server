package com.jaeychoi.omnime.domain.admin;

import java.time.Instant;

/** 관리자 콘솔용 액세스 토큰. 사용자 토큰과 audience가 갈려 있어 서로의 문을 열지 못한다. */
public record AdminAccessToken(String value, Instant expiresAt) {}
